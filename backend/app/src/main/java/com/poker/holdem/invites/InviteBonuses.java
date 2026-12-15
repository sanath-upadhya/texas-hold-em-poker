package com.poker.holdem.invites;

import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The invite bonus ({@code app.invites}): the inviter gets {@code bonusChips} once the player they
 * invited has played {@code handsNeeded} hands at public or private tables, not counting hands the
 * inviter was dealt into. See {@code V36__invite_bonus.sql} for the states.
 *
 * <p>Checks at sign-up ({@link #checkSignUp}): the same email as the inviter's (dots, letter case and
 * {@code +tags} aside) pays nothing; a sign-up from the inviter's last login address, or one of
 * {@code ipBurst} invite sign-ups from one address in {@code ipBurstWindow}, is held for an admin.
 * At payment: at most {@code monthlyCap} per inviter per calendar month (UTC), and both accounts
 * must still be live and unlocked.
 *
 * <p>{@link #sweep} runs every minute on every server; each waiting or held row is taken by one of
 * them ({@code FOR UPDATE SKIP LOCKED}). Held rows only have their hands counted; an admin
 * {@link #allow allows} or {@link #deny denies} them.
 */
@Service
@EnableConfigurationProperties(InviteProperties.class)
public class InviteBonuses {

    private static final Logger log = LoggerFactory.getLogger(InviteBonuses.class);
    private static final int BATCH = 200;

    private final JdbcClient jdbc;
    private final UserRepository users;
    private final ChipTransactionRepository transactions;
    private final InviteProperties props;
    private final Clock clock;

    public InviteBonuses(JdbcClient jdbc, UserRepository users, ChipTransactionRepository transactions,
                         InviteProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.transactions = transactions;
        this.props = props;
        this.clock = clock;
    }

    public InviteProperties properties() {
        return props;
    }

    /** Sets a new referral's starting state (in the sign-up's transaction). */
    void checkSignUp(UUID invitee, UUID inviter, String signupIpHash) {
        Instant now = clock.instant();
        if (!props.bonusEnabled()) {
            decide(invitee, "NOT_PAID", "BONUS_OFF", now);
            return;
        }
        record Emails(String invitee, String inviter, String inviterIp, Timestamp inviterIpAt) {}
        Emails e = jdbc.sql("""
                SELECT n.email AS invitee_email, i.email AS inviter_email, i.last_login_ip_hash, i.last_login_ip_at
                FROM users n, users i WHERE n.id = :n AND i.id = :i
                """).param("n", invitee).param("i", inviter)
                .query((rs, k) -> new Emails(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4)))
                .single();
        if (normalizeEmail(e.invitee()).equals(normalizeEmail(e.inviter()))) {
            decide(invitee, "NOT_PAID", "SELF", now);
            log.info("Invite bonus refused: invitee={} inviter={} reason=SELF", invitee, inviter);
            return;
        }
        if (signupIpHash == null) {
            return;
        }
        jdbc.sql("UPDATE referrals SET signup_ip_hash = :h WHERE invitee_id = :n")
                .param("h", signupIpHash).param("n", invitee).update();
        boolean sameAsInviter = signupIpHash.equals(e.inviterIp()) && e.inviterIpAt() != null
                && e.inviterIpAt().toInstant().isAfter(now.minus(props.ipRetention()));
        if (sameAsInviter) {
            hold(invitee, inviter, "SAME_IP");
            return;
        }
        int fromAddress = jdbc.sql("""
                SELECT count(*) FROM referrals WHERE signup_ip_hash = :h AND created_at > :since
                """).param("h", signupIpHash).param("since", Timestamp.from(now.minus(props.ipBurstWindow())))
                .query(Integer.class).single();
        if (fromAddress >= props.ipBurst()) {
            // Every invite sign-up from that address in the window waits for an admin, not just this one.
            int held = jdbc.sql("""
                    UPDATE referrals SET state = 'HELD', reason = 'MANY_FROM_IP'
                    WHERE signup_ip_hash = :h AND created_at > :since AND state = 'WAITING'
                    """).param("h", signupIpHash).param("since", Timestamp.from(now.minus(props.ipBurstWindow())))
                    .update();
            log.warn("Invite bonuses held: reason=MANY_FROM_IP signUps={} latest={}", fromAddress, invitee);
            for (int i = 0; i < held; i++) {
                AppMetrics.inviteBonus("held");
            }
        }
    }

    private void hold(UUID invitee, UUID inviter, String reason) {
        jdbc.sql("UPDATE referrals SET state = 'HELD', reason = :r WHERE invitee_id = :n")
                .param("r", reason).param("n", invitee).update();
        log.warn("Invite bonus held: invitee={} inviter={} reason={}", invitee, inviter, reason);
        AppMetrics.inviteBonus("held");
    }

    /** Keeps a keyed hash of the address of a login, to compare with later invite sign-ups. */
    @Transactional
    public void rememberLogin(UUID userId, String ipHash) {
        if (ipHash == null) {
            return;
        }
        jdbc.sql("UPDATE users SET last_login_ip_hash = :h, last_login_ip_at = :now WHERE id = :u")
                .param("h", ipHash).param("now", Timestamp.from(clock.instant())).param("u", userId).update();
    }

    /** Counts hands for waiting invites, pays, expires, and clears old address hashes. */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    @Transactional
    public void sweep() {
        Instant now = clock.instant();
        // Held ones too, so an admin sees their hands; those are only counted, never paid here.
        List<Open> open = jdbc.sql("""
                SELECT invitee_id, inviter_id, created_at, state FROM referrals
                WHERE state IN ('WAITING', 'HELD') ORDER BY created_at LIMIT :n FOR UPDATE SKIP LOCKED
                """).param("n", BATCH)
                .query((rs, i) -> new Open(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getTimestamp(3).toInstant(), rs.getString(4).equals("HELD")))
                .list();
        for (Open o : open) {
            check(o, now);
        }
        jdbc.sql("UPDATE referrals SET signup_ip_hash = NULL WHERE signup_ip_hash IS NOT NULL AND created_at < :t")
                .param("t", Timestamp.from(now.minus(props.ipRetention()))).update();
        jdbc.sql("""
                UPDATE users SET last_login_ip_hash = NULL, last_login_ip_at = NULL
                WHERE last_login_ip_hash IS NOT NULL AND last_login_ip_at < :t
                """).param("t", Timestamp.from(now.minus(props.ipRetention()))).update();
    }

    private record Open(UUID invitee, UUID inviter, Instant createdAt, boolean held) {}

    private void check(Open o, Instant now) {
        UUID invitee = o.invitee();
        UUID inviter = o.inviter();
        Instant createdAt = o.createdAt();
        if (!props.bonusEnabled()) {
            decide(invitee, "NOT_PAID", "BONUS_OFF", now);
            return;
        }
        if (!live(invitee)) {
            decide(invitee, "NOT_PAID", "PLAYER_GONE", now);
            return;
        }
        if (!live(inviter)) {
            decide(invitee, "NOT_PAID", "INVITER_GONE", now);
            return;
        }
        int hands = countHands(invitee, inviter, createdAt);
        if (o.held()) {
            return;
        }
        if (hands >= props.handsNeeded()) {
            pay(invitee, inviter, now);
        } else if (!now.isBefore(createdAt.plus(props.waitFor()))) {
            decide(invitee, "EXPIRED", null, now);
            log.info("Invite bonus expired: invitee={} inviter={} hands={}", invitee, inviter, hands);
            AppMetrics.inviteBonus("expired");
        }
    }

    /** Counts (and stores) the invitee's hands since sign-up without the inviter. */
    private int countHands(UUID invitee, UUID inviter, Instant createdAt) {
        int hands = jdbc.sql("""
                SELECT count(*) FROM hand_players hp JOIN hands h ON h.id = hp.hand_id
                WHERE hp.user_id = :n AND h.ended_at IS NOT NULL AND h.started_at >= :since
                  AND NOT EXISTS (SELECT 1 FROM hand_players o WHERE o.hand_id = hp.hand_id AND o.user_id = :i)
                """).param("n", invitee).param("i", inviter).param("since", Timestamp.from(createdAt))
                .query(Integer.class).single();
        jdbc.sql("UPDATE referrals SET hands_counted = :c WHERE invitee_id = :n AND hands_counted <> :c")
                .param("c", Math.min(hands, props.handsNeeded())).param("n", invitee).update();
        return hands;
    }

    /**
     * An admin lets a held bonus through: paid at once if the new player already has the hands
     * (the monthly cap still applies), otherwise it waits for them like any other; expired if the
     * wait is over. Returns the new state. 404 if there's no such invite, 409 if it isn't held.
     */
    @Transactional
    public String allow(UUID invitee, UUID admin) {
        Open o = lockHeld(invitee);
        Instant now = clock.instant();
        if (!live(invitee) || !live(o.inviter())) {
            decide(invitee, "NOT_PAID", live(invitee) ? "INVITER_GONE" : "PLAYER_GONE", now);
        } else if (countHands(invitee, o.inviter(), o.createdAt()) >= props.handsNeeded()) {
            pay(invitee, o.inviter(), now);
        } else if (!now.isBefore(o.createdAt().plus(props.waitFor()))) {
            decide(invitee, "EXPIRED", null, now);
            AppMetrics.inviteBonus("expired");
        } else {
            jdbc.sql("UPDATE referrals SET state = 'WAITING', reason = NULL WHERE invitee_id = :n")
                    .param("n", invitee).update();
        }
        jdbc.sql("UPDATE referrals SET decided_by = :a WHERE invitee_id = :n")
                .param("a", admin).param("n", invitee).update();
        String state = jdbc.sql("SELECT state FROM referrals WHERE invitee_id = :n").param("n", invitee)
                .query(String.class).single();
        log.info("Held invite bonus allowed: invitee={} inviter={} admin={} state={}", invitee, o.inviter(), admin,
                state);
        return state;
    }

    /** An admin refuses a held bonus (not paid, reason DENIED). 404 if no such invite, 409 if it isn't held. */
    @Transactional
    public void deny(UUID invitee, UUID admin) {
        Open o = lockHeld(invitee);
        Instant now = clock.instant();
        decide(invitee, "NOT_PAID", "DENIED", now);
        jdbc.sql("UPDATE referrals SET decided_by = :a WHERE invitee_id = :n")
                .param("a", admin).param("n", invitee).update();
        log.info("Held invite bonus denied: invitee={} inviter={} admin={}", invitee, o.inviter(), admin);
        AppMetrics.inviteBonus("not_paid");
    }

    private Open lockHeld(UUID invitee) {
        Open o = jdbc.sql("""
                SELECT invitee_id, inviter_id, created_at, state FROM referrals WHERE invitee_id = :n FOR UPDATE
                """).param("n", invitee)
                .query((rs, i) -> new Open(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getTimestamp(3).toInstant(), rs.getString(4).equals("HELD")))
                .optional().orElseThrow(() -> new java.util.NoSuchElementException("No such invite"));
        if (!o.held()) {
            throw new io.github.sanathupadhya.webbasics.ConflictException("invite", "This invite isn't held any more");
        }
        return o;
    }

    private void pay(UUID invitee, UUID inviter, Instant now) {
        // Locked, so two servers paying this inviter at once both see the other's payment in the cap.
        UserEntity user = users.findAndLockById(inviter).orElseThrow();
        Instant monthStart = YearMonth.from(now.atZone(ZoneOffset.UTC)).atDay(1).atStartOfDay(ZoneOffset.UTC)
                .toInstant();
        int paidThisMonth = paidSince(inviter, monthStart);
        if (paidThisMonth >= props.monthlyCap()) {
            decide(invitee, "NOT_PAID", "CAP", now);
            log.info("Invite bonus not paid: invitee={} inviter={} reason=CAP", invitee, inviter);
            AppMetrics.inviteBonus("not_paid");
            return;
        }
        String name = jdbc.sql("SELECT username FROM users WHERE id = :n").param("n", invitee)
                .query(String.class).single();
        long chips = props.bonusChips();
        user.credit(chips);
        users.saveAndFlush(user);
        transactions.save(ChipTransactionEntity.inviteBonus(user, chips, name));
        jdbc.sql("""
                UPDATE referrals SET state = 'PAID', reason = NULL, bonus_chips = :c, decided_at = :now
                WHERE invitee_id = :n
                """).param("c", chips).param("now", Timestamp.from(now)).param("n", invitee).update();
        log.info("Invite bonus paid: inviter={} invitee={} chips={} balance={}", user.getUsername(), name, chips,
                user.getChipBalance());
        AppMetrics.inviteBonus("paid");
    }

    /** Bonuses paid to the inviter since {@code since}. */
    public int paidSince(UUID inviter, Instant since) {
        return jdbc.sql("""
                SELECT count(*) FROM referrals WHERE inviter_id = :i AND state = 'PAID' AND decided_at >= :since
                """).param("i", inviter).param("since", Timestamp.from(since)).query(Integer.class).single();
    }

    private boolean live(UUID userId) {
        return jdbc.sql("SELECT 1 FROM users WHERE id = :u AND deleted_at IS NULL AND locked_at IS NULL")
                .param("u", userId).query(Integer.class).optional().isPresent();
    }

    private void decide(UUID invitee, String state, String reason, Instant now) {
        jdbc.sql("UPDATE referrals SET state = :s, reason = :r, decided_at = :now WHERE invitee_id = :n")
                .param("s", state).param("r", reason, java.sql.Types.VARCHAR).param("now", Timestamp.from(now))
                .param("n", invitee).update();
    }

    /** Lower case; for any address, a {@code +tag} is dropped; for Gmail, dots too. */
    static String normalizeEmail(String email) {
        String e = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        int at = e.lastIndexOf('@');
        if (at < 0) {
            return e;
        }
        String local = e.substring(0, at);
        String domain = e.substring(at + 1);
        int plus = local.indexOf('+');
        if (plus >= 0) {
            local = local.substring(0, plus);
        }
        if (domain.equals("googlemail.com")) {
            domain = "gmail.com";
        }
        if (domain.equals("gmail.com")) {
            local = local.replace(".", "");
        }
        return local + "@" + domain;
    }
}
