package com.poker.holdem.admin;

import com.poker.holdem.admin.InviteResponses.AdminInviteeResponse;
import com.poker.holdem.admin.InviteResponses.AdminInvitesResponse;
import com.poker.holdem.admin.InviteResponses.AdminPlayerInvitesResponse;
import com.poker.holdem.admin.InviteResponses.HeldInviteResponse;
import com.poker.holdem.admin.InviteResponses.InvitedByResponse;
import com.poker.holdem.admin.InviteResponses.PausedCodeResponse;
import com.poker.holdem.admin.InviteResponses.TopInviterResponse;
import com.poker.holdem.invites.InviteBonuses;
import com.poker.holdem.invites.InviteProperties;
import com.poker.holdem.invites.Invites;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.ConflictException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin › Invites: held invite bonuses (allow or deny), this month's top inviters, paused invite
 * codes, and one player's invites on their page (reset or unpause their code). Every decision goes
 * to the activity log against the inviter. Admins can't decide their own invites.
 */
@Service
public class AdminInvites {

    private static final Logger log = LoggerFactory.getLogger(AdminInvites.class);
    static final int TOP_INVITERS = 10;
    static final int MAX_LISTED = 200;

    private final JdbcClient jdbc;
    private final Invites invites;
    private final InviteBonuses bonuses;
    private final UserRepository users;
    private final AdminLog adminLog;
    private final Clock clock;

    public AdminInvites(JdbcClient jdbc, Invites invites, InviteBonuses bonuses, UserRepository users,
                        AdminLog adminLog, Clock clock) {
        this.jdbc = jdbc;
        this.invites = invites;
        this.bonuses = bonuses;
        this.users = users;
        this.adminLog = adminLog;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminInvitesResponse overview(UUID adminId) {
        InviteProperties props = bonuses.properties();
        List<HeldInviteResponse> held = jdbc.sql("""
                SELECT r.invitee_id, r.inviter_id, r.created_at, r.reason, r.hands_counted, r.source,
                       i.username AS inviter, i.deleted_at IS NOT NULL AS inviter_deleted,
                       n.username AS player, n.deleted_at IS NOT NULL AS player_deleted
                FROM referrals r JOIN users i ON i.id = r.inviter_id JOIN users n ON n.id = r.invitee_id
                WHERE r.state = 'HELD'
                ORDER BY r.created_at
                LIMIT :n
                """).param("n", MAX_LISTED)
                .query((rs, k) -> new HeldInviteResponse(rs.getObject("invitee_id", UUID.class).toString(),
                        name(rs, "inviter"), name(rs, "player"), rs.getTimestamp("created_at").toInstant(),
                        rs.getString("reason"), rs.getInt("hands_counted"), rs.getString("source").equals("TABLE"),
                        rs.getObject("inviter_id", UUID.class).equals(adminId)))
                .list();
        List<TopInviterResponse> top = jdbc.sql("""
                SELECT u.username, count(*) AS sign_ups,
                       count(*) FILTER (WHERE r.state = 'PAID') AS paid,
                       coalesce(sum(r.bonus_chips) FILTER (WHERE r.state = 'PAID'), 0) AS chips
                FROM referrals r JOIN users u ON u.id = r.inviter_id
                WHERE r.created_at >= :since AND u.deleted_at IS NULL
                GROUP BY u.id, u.username
                ORDER BY sign_ups DESC, paid DESC, u.username
                LIMIT :n
                """).param("since", Timestamp.from(monthStart())).param("n", TOP_INVITERS)
                .query((rs, k) -> new TopInviterResponse(rs.getString("username"), rs.getInt("sign_ups"),
                        rs.getInt("paid"), rs.getLong("chips")))
                .list();
        List<PausedCodeResponse> paused = jdbc.sql("""
                SELECT u.username, u.invite_code_paused_at,
                       (SELECT count(*) FROM referrals r
                        WHERE r.inviter_id = u.id AND r.source = 'PERSONAL'
                          AND r.created_at > u.invite_code_paused_at - CAST(:window AS interval)
                          AND r.created_at <= u.invite_code_paused_at) AS sign_ups
                FROM users u
                WHERE u.invite_code_paused_at IS NOT NULL AND u.deleted_at IS NULL
                ORDER BY u.invite_code_paused_at DESC
                LIMIT :n
                """).param("window", props.codePauseWindow().toSeconds() + " seconds").param("n", MAX_LISTED)
                .query((rs, k) -> new PausedCodeResponse(rs.getString("username"),
                        rs.getTimestamp("invite_code_paused_at").toInstant(), rs.getInt("sign_ups")))
                .list();
        return new AdminInvitesResponse(held, top, paused, props.bonusEnabled() ? props.bonusChips() : 0,
                props.handsNeeded(), props.monthlyCap(), props.codePauseSignUps());
    }

    /** Lets a held bonus through ({@link InviteBonuses#allow}); returns the invite's new state. */
    @Transactional
    public String allow(UUID adminId, String inviteId, String reason) {
        Referral r = referral(inviteId, adminId, "allow");
        String state = bonuses.allow(r.invitee(), adminId);
        adminLog.recordDetail(adminId, r.inviter(), AdminActionType.INVITE_ALLOW,
                "(invited " + r.player() + ", " + outcome(state) + ")", blankToNull(reason), clock.instant());
        log.info("Admin allowed invite bonus: inviter={} player={} state={} by={}", r.inviter(), r.player(), state,
                adminId);
        return state;
    }

    /** Refuses a held bonus ({@link InviteBonuses#deny}). */
    @Transactional
    public void deny(UUID adminId, String inviteId, String reason) {
        Referral r = referral(inviteId, adminId, "deny");
        bonuses.deny(r.invitee(), adminId);
        adminLog.recordDetail(adminId, r.inviter(), AdminActionType.INVITE_DENY, "(invited " + r.player() + ")",
                reason.strip(), clock.instant());
        log.info("Admin denied invite bonus: inviter={} player={} by={}", r.inviter(), r.player(), adminId);
    }

    /** One player's invites. 404 if no live account. */
    @Transactional(readOnly = true)
    public AdminPlayerInvitesResponse forPlayer(String username) {
        return player(find(username).getId());
    }

    /** Gives the player a new invite code (their old link stops working). */
    @Transactional
    public AdminPlayerInvitesResponse resetCode(UUID adminId, String username, String reason) {
        UserEntity user = find(username);
        invites.newCode(user.getId());
        adminLog.record(adminId, user.getId(), AdminActionType.INVITE_CODE_RESET, blankToNull(reason),
                clock.instant());
        log.info("Admin reset invite code: user={} by={}", user.getUsername(), adminId);
        return player(user.getId());
    }

    /** Lets a paused invite code work again. 409 if it isn't paused or it's the admin's own. */
    @Transactional
    public AdminPlayerInvitesResponse unpause(UUID adminId, String username, String reason) {
        UserEntity user = find(username);
        if (user.getId().equals(adminId)) {
            throw new ConflictException("unpause", "You can't unpause your own invite code");
        }
        if (!invites.unpause(user.getId())) {
            throw new ConflictException("unpause", user.getUsername() + "'s invite code isn't paused");
        }
        adminLog.record(adminId, user.getId(), AdminActionType.INVITE_CODE_UNPAUSE, blankToNull(reason),
                clock.instant());
        log.info("Admin unpaused invite code: user={} by={}", user.getUsername(), adminId);
        return player(user.getId());
    }

    private AdminPlayerInvitesResponse player(UUID id) {
        InviteProperties props = bonuses.properties();
        record Code(String code, Timestamp pausedAt) {}
        Code code = jdbc.sql("SELECT invite_code, invite_code_paused_at FROM users WHERE id = :u").param("u", id)
                .query((rs, k) -> new Code(rs.getString(1), rs.getTimestamp(2))).single();
        InvitedByResponse invitedBy = jdbc.sql("""
                SELECT i.username AS inviter, i.deleted_at IS NOT NULL AS inviter_deleted, r.source, r.created_at,
                       r.state, r.reason
                FROM referrals r JOIN users i ON i.id = r.inviter_id
                WHERE r.invitee_id = :u
                """).param("u", id)
                .query((rs, k) -> new InvitedByResponse(name(rs, "inviter"), rs.getString("source").equals("TABLE"),
                        rs.getTimestamp("created_at").toInstant(), rs.getString("state"), rs.getString("reason")))
                .optional().orElse(null);
        List<AdminInviteeResponse> invited = jdbc.sql("""
                SELECT r.invitee_id, n.username AS player, n.deleted_at IS NOT NULL AS player_deleted, r.created_at,
                       r.source, r.state, r.reason, r.hands_counted, r.bonus_chips,
                       d.username AS decider, d.deleted_at IS NOT NULL AS decider_deleted
                FROM referrals r JOIN users n ON n.id = r.invitee_id LEFT JOIN users d ON d.id = r.decided_by
                WHERE r.inviter_id = :u
                ORDER BY r.created_at DESC
                LIMIT :n
                """).param("u", id).param("n", MAX_LISTED)
                .query((rs, k) -> new AdminInviteeResponse(rs.getObject("invitee_id", UUID.class).toString(),
                        name(rs, "player"), rs.getTimestamp("created_at").toInstant(),
                        rs.getString("source").equals("TABLE"), rs.getString("state"), rs.getString("reason"),
                        rs.getInt("hands_counted"), rs.getObject("bonus_chips", Long.class),
                        rs.getString("decider") == null ? null : name(rs, "decider")))
                .list();
        long earned = jdbc.sql("""
                SELECT coalesce(sum(bonus_chips), 0) FROM referrals WHERE inviter_id = :u AND state = 'PAID'
                """).param("u", id).query(Long.class).single();
        return new AdminPlayerInvitesResponse(code.code(),
                code.pausedAt() == null ? null : code.pausedAt().toInstant(), invitedBy, invited,
                bonuses.paidSince(id, monthStart()), props.monthlyCap(), earned, props.handsNeeded());
    }

    private record Referral(UUID invitee, UUID inviter, String player) {}

    private Referral referral(String inviteId, UUID adminId, String what) {
        UUID invitee;
        try {
            invitee = UUID.fromString(inviteId);
        } catch (IllegalArgumentException e) {
            throw new NoSuchElementException("No such invite");
        }
        Referral r = jdbc.sql("""
                SELECT r.invitee_id, r.inviter_id, n.username AS player, n.deleted_at IS NOT NULL AS player_deleted
                FROM referrals r JOIN users n ON n.id = r.invitee_id WHERE r.invitee_id = :n
                """).param("n", invitee)
                .query((rs, k) -> new Referral(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        name(rs, "player")))
                .optional().orElseThrow(() -> new NoSuchElementException("No such invite"));
        if (r.inviter().equals(adminId)) {
            throw new ConflictException(what, "You can't " + what + " a bonus for your own invite");
        }
        return r;
    }

    private UserEntity find(String username) {
        return users.findByUsernameIgnoreCase(username)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new NoSuchElementException("No account with that username"));
    }

    private Instant monthStart() {
        return YearMonth.from(clock.instant().atZone(ZoneOffset.UTC)).atDay(1).atStartOfDay(ZoneOffset.UTC)
                .toInstant();
    }

    private static String name(ResultSet rs, String column) throws SQLException {
        return rs.getBoolean(column + "_deleted") ? AdminLog.DELETED_PLAYER : rs.getString(column);
    }

    private static String outcome(String state) {
        return switch (state) {
            case "PAID" -> "paid";
            case "WAITING" -> "waiting for hands";
            case "EXPIRED" -> "expired";
            default -> "not paid";
        };
    }

    private static String blankToNull(String reason) {
        return reason == null || reason.isBlank() ? null : reason.strip();
    }
}
