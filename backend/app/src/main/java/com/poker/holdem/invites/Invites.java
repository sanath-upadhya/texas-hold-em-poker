package com.poker.holdem.invites;

import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.persistence.entity.Avatar;
import io.github.sanathupadhya.friends.Friends;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invites for people who don't play yet. Every player has a personal invite code (made the first
 * time they look at it) for the link {@code /invite/{code}}; a private table's {@code /join} link
 * counts as an invite from its host. Whoever signs up through one gets a {@code referrals} row
 * naming the inviter, and the two become friends ({@link Friends#befriendInvited}).
 *
 * <p>Personal codes are {@value #CODE_LENGTH} characters, table codes 6, so one lookup
 * ({@link #lookup}) tells them apart.
 */
@Service
public class Invites {

    private static final Logger log = LoggerFactory.getLogger(Invites.class);

    /** Letters and digits without the look-alikes 0/O and 1/I, like table codes. */
    static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    public static final int CODE_LENGTH = 8;

    public enum Source { PERSONAL, TABLE }

    /** Who a code invites you from, for the sign-up page; {@code tableName} only for a table link. */
    public record Inviter(UUID id, String username, Avatar avatar, String tableName, Long tableId, Source source) {}

    /**
     * A player who signed up through your invite ({@code username} null for a deleted account), with
     * the bonus: its state and reason (see {@code V36__invite_bonus.sql}), hands counted so far and
     * chips paid.
     */
    public record Joined(String username, Avatar avatar, Instant joinedAt, Source source, String state,
                         String reason, int hands, Long bonusChips) {}

    /** A lobby notice for the inviter: someone {@code JOINED}, or their bonus was {@code PAID}. */
    public record Notice(String kind, String username, Avatar avatar, Instant at, Long chips) {}

    private final JdbcClient jdbc;
    private final Friends friends;
    private final InviteBonuses bonuses;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public Invites(JdbcClient jdbc, Friends friends, InviteBonuses bonuses, Clock clock) {
        this.jdbc = jdbc;
        this.friends = friends;
        this.bonuses = bonuses;
        this.clock = clock;
    }

    /** The player's invite code, made now if they have none yet. */
    @Transactional
    public String codeFor(UUID userId) {
        List<String> codes = jdbc.sql("SELECT invite_code FROM users WHERE id = :u FOR UPDATE")
                .param("u", userId).query(String.class).list();
        if (codes.isEmpty()) {
            throw new java.util.NoSuchElementException("No such player");
        }
        return codes.getFirst() != null ? codes.getFirst() : setNewCode(userId);
    }

    /** Gives the player a fresh code; links with the old one stop working. A paused code stays paused. */
    @Transactional
    public String newCode(UUID userId) {
        jdbc.sql("SELECT id FROM users WHERE id = :u FOR UPDATE").param("u", userId).query(UUID.class).single();
        String code = setNewCode(userId);
        log.info("Invite code replaced: user={}", userId);
        return code;
    }

    /**
     * Who invites you with this code: a player's personal code (live, unlocked accounts only) or an
     * open private table's code (its host). Empty for anything else.
     */
    @Transactional(readOnly = true)
    public Optional<Inviter> lookup(String code) {
        String c = normalize(code);
        if (c.isEmpty() || c.length() > 16) {
            return Optional.empty();
        }
        if (c.length() == CODE_LENGTH) {
            return jdbc.sql("""
                    SELECT id, username, avatar FROM users
                    WHERE invite_code = :c AND deleted_at IS NULL AND locked_at IS NULL
                      AND invite_code_paused_at IS NULL
                    """).param("c", c)
                    .query((rs, i) -> new Inviter(rs.getObject("id", UUID.class), rs.getString("username"),
                            avatar(rs), null, null, Source.PERSONAL))
                    .optional();
        }
        return jdbc.sql("""
                SELECT u.id, u.username, u.avatar, t.name, t.id AS table_id
                FROM poker_tables t JOIN users u ON u.id = t.host_user_id
                WHERE t.invite_code = :c AND t.status = 'OPEN' AND u.deleted_at IS NULL AND u.locked_at IS NULL
                """).param("c", c)
                .query((rs, i) -> new Inviter(rs.getObject("id", UUID.class), rs.getString("username"), avatar(rs),
                        rs.getString("name"), rs.getLong("table_id"), Source.TABLE))
                .optional();
    }

    /**
     * Records who invited a new account and makes them friends. A personal code wins over a table
     * code; codes that no longer work are ignored (the account is made either way).
     */
    @Transactional
    public void recordSignUp(UUID newPlayer, String inviteCode, String tableInviteCode, String signupIpHash) {
        Optional<Inviter> inviter = Optional.ofNullable(inviteCode).flatMap(this::lookup)
                .or(() -> Optional.ofNullable(tableInviteCode).flatMap(this::lookup));
        if (inviter.isEmpty()) {
            if (inviteCode != null || tableInviteCode != null) {
                log.info("Sign-up invite no longer works: user={}", newPlayer);
            }
            return;
        }
        Inviter from = inviter.get();
        if (from.id().equals(newPlayer)) {
            return;
        }
        jdbc.sql("""
                INSERT INTO referrals (invitee_id, inviter_id, source, private_table_id, created_at)
                VALUES (:invitee, :inviter, :source, :table, :now)
                """).param("invitee", newPlayer).param("inviter", from.id()).param("source", from.source().name())
                .param("table", from.tableId(), java.sql.Types.BIGINT)
                .param("now", Timestamp.from(clock.instant())).update();
        friends.befriendInvited(from.id(), newPlayer);
        bonuses.checkSignUp(newPlayer, from.id(), signupIpHash);
        AppMetrics.inviteSignUp();
        log.info("Signed up from invite: user={} inviter={} source={}", newPlayer, from.id(), from.source());
        if (from.source() == Source.PERSONAL) {
            pauseIfBusy(from.id());
        }
    }

    /**
     * Pauses the inviter's personal code once it has brought {@code code-pause-sign-ups} sign-ups
     * within {@code code-pause-window} (counting from the last unpause): a sign of a script.
     */
    private void pauseIfBusy(UUID inviter) {
        InviteProperties props = bonuses.properties();
        Instant now = clock.instant();
        int recent = jdbc.sql("""
                SELECT count(*) FROM referrals r JOIN users u ON u.id = r.inviter_id
                WHERE r.inviter_id = :i AND r.source = 'PERSONAL' AND r.created_at > :since
                  AND (u.invite_code_unpaused_at IS NULL OR r.created_at > u.invite_code_unpaused_at)
                """).param("i", inviter).param("since", Timestamp.from(now.minus(props.codePauseWindow())))
                .query(Integer.class).single();
        if (recent >= props.codePauseSignUps()) {
            int paused = jdbc.sql("""
                    UPDATE users SET invite_code_paused_at = :now WHERE id = :i AND invite_code_paused_at IS NULL
                    """).param("now", Timestamp.from(now)).param("i", inviter).update();
            if (paused > 0) {
                log.warn("Invite code paused: user={} signUps={} window={}", inviter, recent,
                        props.codePauseWindow());
                AppMetrics.inviteCodePaused();
            }
        }
    }

    /** When the player's personal code was paused for too many sign-ups; empty if it isn't. */
    @Transactional(readOnly = true)
    public Optional<Instant> pausedAt(UUID userId) {
        return jdbc.sql("SELECT invite_code_paused_at FROM users WHERE id = :u").param("u", userId)
                .query((rs, i) -> rs.getTimestamp(1)).optional().flatMap(Optional::ofNullable)
                .map(Timestamp::toInstant);
    }

    /** Lets a paused code work again; returns false if it wasn't paused. */
    @Transactional
    public boolean unpause(UUID userId) {
        return jdbc.sql("""
                UPDATE users SET invite_code_paused_at = NULL, invite_code_unpaused_at = :now
                WHERE id = :u AND invite_code_paused_at IS NOT NULL
                """).param("now", Timestamp.from(clock.instant())).param("u", userId).update() > 0;
    }

    /** Who signed up through the player's invites, newest first. */
    @Transactional(readOnly = true)
    public List<Joined> joined(UUID inviter) {
        return jdbc.sql("""
                SELECT u.username, u.avatar, u.deleted_at IS NOT NULL AS deleted, r.created_at, r.source,
                       r.state, r.reason, r.hands_counted, r.bonus_chips
                FROM referrals r JOIN users u ON u.id = r.invitee_id
                WHERE r.inviter_id = :me
                ORDER BY r.created_at DESC
                """).param("me", inviter)
                .query((rs, i) -> {
                    boolean deleted = rs.getBoolean("deleted");
                    return new Joined(deleted ? null : rs.getString("username"), deleted ? null : avatar(rs),
                            rs.getTimestamp("created_at").toInstant(), Source.valueOf(rs.getString("source")),
                            rs.getString("state"), rs.getString("reason"), rs.getInt("hands_counted"),
                            rs.getObject("bonus_chips", Long.class));
                })
                .list();
    }

    /** The inviter's lobby notices not dismissed yet, newest first (deleted accounts left out). */
    @Transactional(readOnly = true)
    public List<Notice> notices(UUID inviter) {
        return jdbc.sql("""
                SELECT 'PAID' AS kind, u.username, u.avatar, r.decided_at AS at, r.bonus_chips
                FROM referrals r JOIN users u ON u.id = r.invitee_id
                WHERE r.inviter_id = :me AND r.state = 'PAID' AND NOT r.paid_seen AND u.deleted_at IS NULL
                UNION ALL
                SELECT 'JOINED', u.username, u.avatar, r.created_at, NULL
                FROM referrals r JOIN users u ON u.id = r.invitee_id
                WHERE r.inviter_id = :me AND NOT r.joined_seen AND u.deleted_at IS NULL
                  AND NOT (r.state = 'PAID' AND NOT r.paid_seen)
                ORDER BY at DESC
                LIMIT 20
                """).param("me", inviter)
                .query((rs, i) -> new Notice(rs.getString("kind"), rs.getString("username"), avatar(rs),
                        rs.getTimestamp("at").toInstant(), rs.getObject("bonus_chips", Long.class)))
                .list();
    }

    /** Dismisses all the inviter's lobby notices. */
    @Transactional
    public void dismissNotices(UUID inviter) {
        jdbc.sql("""
                UPDATE referrals SET joined_seen = TRUE, paid_seen = paid_seen OR state = 'PAID'
                WHERE inviter_id = :me AND (NOT joined_seen OR (state = 'PAID' AND NOT paid_seen))
                """).param("me", inviter).update();
    }

    /** Removes the account's rows when it's deleted, in the deleting transaction. */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        forgetUser(event.userId());
    }

    /** A deleted account's link stops working (its referrals stay, shown as "Deleted player"). */
    public void forgetUser(UUID userId) {
        jdbc.sql("UPDATE users SET invite_code = NULL WHERE id = :u").param("u", userId).update();
    }

    /** Codes come from links and are typed by hand: ignore case, spaces and dashes. */
    public static String normalize(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private String setNewCode(UUID userId) {
        for (int attempt = 0; ; attempt++) {
            String code = randomCode();
            try {
                jdbc.sql("SAVEPOINT invite_code").update();
                jdbc.sql("UPDATE users SET invite_code = :c WHERE id = :u").param("c", code).param("u", userId)
                        .update();
                jdbc.sql("RELEASE SAVEPOINT invite_code").update();
                return code;
            } catch (DuplicateKeyException e) {
                jdbc.sql("ROLLBACK TO SAVEPOINT invite_code").update();
                if (attempt >= 5) {
                    throw e;
                }
            }
        }
    }

    private String randomCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    private static Avatar avatar(ResultSet rs) throws SQLException {
        String value = rs.getString("avatar");
        return value == null ? null : Avatar.valueOf(value);
    }
}
