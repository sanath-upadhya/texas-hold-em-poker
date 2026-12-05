package com.poker.holdem.admin;

import com.poker.holdem.auth.ConflictException;
import com.poker.holdem.auth.InvalidFieldException;
import com.poker.holdem.logging.LogValues;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin console's players: search, one player's page, and chip adjustments. Admins see the
 * real last-seen time (not what "Appear offline" shows friends) and the full email on the player
 * page; search results mask it.
 */
@Service
@EnableConfigurationProperties(AdminProperties.class)
public class AdminUsers {

    private static final Logger log = LoggerFactory.getLogger(AdminUsers.class);

    static final int PAGE_SIZE = 25;
    static final int MAX_QUERY_LENGTH = 100;
    /** Chip changes and admin actions on the player page. */
    static final int RECENT = 20;

    public enum Filter { ALL, STAFF }

    private final JdbcClient jdbc;
    private final UserRepository users;
    private final ChipTransactionRepository transactions;
    private final AdminLog adminLog;
    private final AdminProperties props;
    private final Clock clock;

    public AdminUsers(JdbcClient jdbc, UserRepository users, ChipTransactionRepository transactions,
                      AdminLog adminLog, AdminProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.transactions = transactions;
        this.adminLog = adminLog;
        this.props = props;
        this.clock = clock;
    }

    /**
     * Live accounts whose username or email contains {@code query} (any case; all accounts when
     * blank), most recently seen first. {@code page} counts from 0.
     */
    @Transactional(readOnly = true)
    public AdminUserPageResponse search(String query, Filter filter, int page) {
        String q = query == null ? "" : query.strip();
        if (q.length() > MAX_QUERY_LENGTH) {
            throw new InvalidFieldException("q", "At most " + MAX_QUERY_LENGTH + " characters");
        }
        int p = Math.max(page, 0);
        String pattern = "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                .replace("_", "\\_") + "%";
        String where = """
                FROM users u
                WHERE u.deleted_at IS NULL
                  AND (lower(u.username) LIKE :pattern ESCAPE '\\' OR lower(u.email) LIKE :pattern ESCAPE '\\')
                  AND (:staffOnly = FALSE OR u.role <> 'PLAYER')
                """;
        boolean staffOnly = filter == Filter.STAFF;
        long total = jdbc.sql("SELECT count(*) " + where)
                .param("pattern", pattern).param("staffOnly", staffOnly)
                .query(Long.class).single();
        List<AdminUserSummaryResponse> rows = jdbc.sql("""
                SELECT u.username, u.email, u.avatar, u.role, u.last_seen_at,
                       u.chip_balance + coalesce((SELECT sum(s.stack) FROM table_seats s WHERE s.user_id = u.id), 0) AS chips,
                       (SELECT count(*) FROM hand_players hp WHERE hp.user_id = u.id) AS hands,
                       EXISTS (SELECT 1 FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
                               WHERE s.user_id = u.id AND t.status = 'OPEN') AS playing
                """ + where + """
                ORDER BY u.last_seen_at DESC NULLS LAST, lower(u.username)
                LIMIT :size OFFSET :offset
                """)
                .param("pattern", pattern).param("staffOnly", staffOnly)
                .param("size", PAGE_SIZE).param("offset", (long) p * PAGE_SIZE)
                .query((rs, i) -> new AdminUserSummaryResponse(rs.getString("username"),
                        LogValues.maskEmail(rs.getString("email")), avatar(rs.getString("avatar")),
                        Role.valueOf(rs.getString("role")), rs.getLong("chips"), rs.getLong("hands"),
                        instant(rs.getTimestamp("last_seen_at")), rs.getBoolean("playing")))
                .list();
        return new AdminUserPageResponse(rows, p, PAGE_SIZE, total);
    }

    /** One live account's page. 404 if there's no live account with that username. */
    @Transactional(readOnly = true)
    public AdminUserResponse get(UUID adminId, String username) {
        return page(adminId, find(username));
    }

    /**
     * Adds (positive) or removes (negative) chips from a player's balance, never their stacks at
     * tables. Saved as an {@code ADJUSTMENT} chip transaction with the reason, and in the activity
     * log. Errors: 400 on {@code amount} if zero or over the limit, 409 on {@code amount} if it
     * would take the balance below zero, 409 for your own account.
     */
    @Transactional
    public AdminUserResponse adjustChips(UUID adminId, String username, long amount, String reason) {
        long max = props.maxChipAdjustment();
        if (amount == 0) {
            throw new InvalidFieldException("amount", "Enter an amount other than zero");
        }
        if (Math.abs(amount) > max) {
            throw new InvalidFieldException("amount", "At most %,d chips at a time".formatted(max));
        }
        UUID targetId = find(username).getId();
        if (targetId.equals(adminId)) {
            throw new ConflictException("amount", "You can't adjust your own chips");
        }
        // Locked, like every other balance change, so a buy-in at the same moment can't race it.
        UserEntity user = users.findAndLockById(targetId).orElseThrow();
        if (amount < 0 && -amount > user.getChipBalance()) {
            throw new ConflictException("amount", "%s has only %,d chips in their balance"
                    .formatted(user.getUsername(), user.getChipBalance()));
        }
        if (amount > 0) {
            user.credit(amount);
        } else {
            user.debit(-amount);
        }
        users.saveAndFlush(user);
        String why = reason.strip();
        transactions.save(ChipTransactionEntity.adjustment(user, amount, why));
        adminLog.chipsAdjusted(adminId, targetId, amount, why, clock.instant());
        log.info("Chips adjusted: user={} amount={} balance={} by={}", user.getUsername(), amount,
                user.getChipBalance(), adminName(adminId));
        return page(adminId, user);
    }

    String adminName(UUID adminId) {
        return users.findById(adminId).map(UserEntity::getUsername).orElse("?");
    }

    private UserEntity find(String username) {
        return users.findByUsernameIgnoreCase(username)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new NoSuchElementException("No account with that username"));
    }

    private AdminUserResponse page(UUID adminId, UserEntity user) {
        UUID id = user.getId();
        Instant lastSeen = jdbc.sql("SELECT last_seen_at FROM users WHERE id = :id").param("id", id)
                .query((rs, i) -> rs.getTimestamp(1)).list().stream().filter(java.util.Objects::nonNull)
                .map(Timestamp::toInstant).findFirst().orElse(null);
        List<AdminSeatResponse> seats = jdbc.sql("""
                SELECT t.id, t.name, t.host_user_id IS NOT NULL AS private, s.stack
                FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
                WHERE s.user_id = :id ORDER BY s.joined_at
                """).param("id", id)
                .query((rs, i) -> new AdminSeatResponse(rs.getLong("id"), rs.getString("name"),
                        rs.getBoolean("private"), rs.getLong("stack")))
                .list();
        long hands = jdbc.sql("SELECT count(*) FROM hand_players WHERE user_id = :id").param("id", id)
                .query(Long.class).single();
        long net = jdbc.sql("""
                SELECT coalesce(sum(hp.net_result), 0) FROM hand_players hp
                JOIN hands h ON h.id = hp.hand_id JOIN poker_tables pt ON pt.id = h.table_id
                WHERE hp.user_id = :id AND pt.host_user_id IS NULL
                """).param("id", id).query(Long.class).single();
        List<AdminChipChangeResponse> chips = jdbc.sql("""
                SELECT c.id, c.type, c.amount, c.balance_after, t.name AS table_name, c.note, c.created_at
                FROM chip_transactions c LEFT JOIN poker_tables t ON t.id = c.table_id
                WHERE c.user_id = :id ORDER BY c.created_at DESC, c.id DESC LIMIT :size
                """).param("id", id).param("size", RECENT)
                .query((rs, i) -> new AdminChipChangeResponse(rs.getLong("id"),
                        ChipTransactionType.valueOf(rs.getString("type")), rs.getLong("amount"),
                        rs.getLong("balance_after"), rs.getString("table_name"), rs.getString("note"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
        long atTables = seats.stream().mapToLong(AdminSeatResponse::stack).sum();
        return new AdminUserResponse(user.getUsername(), user.getEmail(), user.getAvatar(), user.getRole(),
                id.equals(adminId), user.getCreatedAt(), lastSeen, user.getChipBalance(), atTables, seats, hands,
                net, chips, adminLog.forTarget(id, RECENT));
    }

    private static Avatar avatar(String name) {
        return name == null ? null : Avatar.valueOf(name);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
