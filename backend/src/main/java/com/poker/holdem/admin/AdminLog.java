package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The admin activity log ({@code admin_actions}): every role change, chip adjustment, lock, unlock
 * and delete, every change to the bots and every deploy asked for in the app (no target account), who made it and why. Rows are only ever added (the table refuses updates and deletes).
 */
@Component
public class AdminLog {

    static final String DELETED_PLAYER = "Deleted player";

    private static final String SELECT = """
            SELECT a.id, a.created_at, a.action, a.from_role, a.to_role, a.amount, a.reason, a.detail, a.target_id,
                   a.admin_id, ad.username AS admin_name, ad.deleted_at IS NOT NULL AS admin_deleted,
                   tu.username AS target_name, tu.deleted_at IS NOT NULL AS target_deleted
            FROM admin_actions a
            LEFT JOIN users tu ON tu.id = a.target_id
            LEFT JOIN users ad ON ad.id = a.admin_id
            """;

    private final JdbcClient jdbc;

    public AdminLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void roleChanged(UUID adminId, UUID targetId, Role from, Role to, String reason, Instant at) {
        insert(adminId, targetId, AdminActionType.ROLE_CHANGE, from, to, null, reason, at);
    }

    void chipsAdjusted(UUID adminId, UUID targetId, long amount, String reason, Instant at) {
        insert(adminId, targetId, AdminActionType.CHIP_ADJUSTMENT, null, null, amount, reason, at);
    }

    void record(UUID adminId, UUID targetId, AdminActionType action, String reason, Instant at) {
        insert(adminId, targetId, action, null, null, null, reason, at);
    }

    /** An action on an account with a {@code detail} saying what changed (invite decisions). */
    void recordDetail(UUID adminId, UUID targetId, AdminActionType action, String detail, String reason,
                      Instant at) {
        jdbc.sql("""
                INSERT INTO admin_actions (admin_id, target_id, action, detail, reason, created_at)
                VALUES (:admin, :target, :action, :detail, :reason, :at)
                """)
                .param("admin", adminId).param("target", targetId).param("action", action.name())
                .param("detail", detail).param("reason", reason).param("at", Timestamp.from(at))
                .update();
    }

    /** A change to the bots: no target account; {@code detail} says what changed. */
    void botChanged(UUID adminId, AdminActionType action, String detail, String reason, Instant at) {
        untargeted(adminId, action, detail, reason, at);
    }

    /** An action with no target account (bots, deploys); {@code detail} says what changed. */
    void untargeted(UUID adminId, AdminActionType action, String detail, String reason, Instant at) {
        jdbc.sql("""
                INSERT INTO admin_actions (admin_id, action, detail, reason, created_at)
                VALUES (:admin, :action, :detail, :reason, :at)
                """)
                .param("admin", adminId).param("action", action.name()).param("detail", detail)
                .param("reason", reason).param("at", Timestamp.from(at))
                .update();
    }

    /** The newest {@code size} actions with an id below {@code before}. */
    List<AdminActionResponse> page(long before, int size) {
        return jdbc.sql(SELECT + "WHERE a.id < :before ORDER BY a.id DESC LIMIT :size")
                .param("before", before).param("size", size)
                .query(AdminLog::row).list();
    }

    /** The newest {@code size} actions on one account. */
    List<AdminActionResponse> forTarget(UUID targetId, int size) {
        return jdbc.sql(SELECT + "WHERE a.target_id = :target ORDER BY a.id DESC LIMIT :size")
                .param("target", targetId).param("size", size)
                .query(AdminLog::row).list();
    }

    private void insert(UUID adminId, UUID targetId, AdminActionType action, Role from, Role to, Long amount,
                        String reason, Instant at) {
        jdbc.sql("""
                INSERT INTO admin_actions (admin_id, target_id, action, from_role, to_role, amount, reason, created_at)
                VALUES (:admin, :target, :action, :from, :to, :amount, :reason, :at)
                """)
                .param("admin", adminId).param("target", targetId).param("action", action.name())
                .param("from", from == null ? null : from.name()).param("to", to == null ? null : to.name())
                .param("amount", amount).param("reason", reason).param("at", Timestamp.from(at))
                .update();
    }

    private static AdminActionResponse row(ResultSet rs, int i) throws SQLException {
        String admin = rs.getObject("admin_id") == null ? null
                : rs.getBoolean("admin_deleted") ? DELETED_PLAYER : rs.getString("admin_name");
        String target = rs.getObject("target_id") == null ? null
                : rs.getBoolean("target_deleted") ? DELETED_PLAYER : rs.getString("target_name");
        long amount = rs.getLong("amount");
        Long amountOrNull = rs.wasNull() ? null : amount;
        return new AdminActionResponse(rs.getLong("id"), rs.getTimestamp("created_at").toInstant(), admin, target,
                AdminActionType.valueOf(rs.getString("action")), role(rs.getString("from_role")),
                role(rs.getString("to_role")), amountOrNull, rs.getString("reason"), rs.getString("detail"));
    }

    private static Role role(String name) {
        return name == null ? null : Role.valueOf(name);
    }
}
