package io.github.sanathupadhya.auth.reset;

import io.github.sanathupadhya.auth.AccessTokens;
import io.github.sanathupadhya.auth.AccountLockedException;
import io.github.sanathupadhya.auth.AccountRegistry;
import io.github.sanathupadhya.auth.AuthAccount;
import io.github.sanathupadhya.auth.AuthAccounts;
import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.CodeExpiredException;
import io.github.sanathupadhya.auth.CodeSent;
import io.github.sanathupadhya.auth.InvalidCodeException;
import io.github.sanathupadhya.auth.InvalidCredentialsException;
import io.github.sanathupadhya.auth.LoginService;
import io.github.sanathupadhya.auth.PasswordResetNotFoundException;
import io.github.sanathupadhya.auth.SignedIn;
import io.github.sanathupadhya.auth.codes.SendWindow;
import io.github.sanathupadhya.auth.codes.VerificationCodes;
import io.github.sanathupadhya.auth.mail.VerificationEmailSender;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.LogValues;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forgot password: {@link #start} emails a 6-digit code to the account's address, {@link #confirm}
 * sets the new password if the code is right and still valid, and signs the account in. Same rules
 * and limits as sign-up codes ({@code auth.codes}).
 *
 * <p>An address with no account is handled the same way (a request is kept and counted against the
 * limits) except that nothing is emailed and no code matches, so the answers don't reveal which
 * addresses have accounts.
 */
public class PasswordResets {

    private static final Logger log = LoggerFactory.getLogger(PasswordResets.class);
    private static final String START_AGAIN = "Too many incorrect codes. Please start again.";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuthAccounts accounts;
    private final AccountRegistry registry;
    private final PasswordEncoder passwordEncoder;
    private final VerificationCodes codes;
    private final VerificationEmailSender emailSender;
    private final AccessTokens tokens;
    private final AuthProperties props;
    private final Clock clock;

    public PasswordResets(JdbcClient jdbc, TransactionTemplate tx, AuthAccounts accounts, AccountRegistry registry,
                          PasswordEncoder passwordEncoder, VerificationCodes codes,
                          VerificationEmailSender emailSender, AccessTokens tokens, AuthProperties props,
                          Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.accounts = accounts;
        this.registry = registry;
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.emailSender = emailSender;
        this.tokens = tokens;
        this.props = props;
        this.clock = clock;
    }

    private record Reset(UUID id, String email, String accountId, String codeHash, Instant expiresAt, int attempts,
                         SendWindow window) {
    }

    /** Step 1: emails a code if an account has this address. Asking again sends a new code. */
    public CodeSent start(String rawEmail) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        return tx.execute(status -> {
            Instant now = now();
            Optional<Reset> existing = jdbc.sql("SELECT * FROM password_resets WHERE lower(email) = lower(:email) FOR UPDATE")
                    .param("email", email).query(PasswordResets::reset).optional();
            existing.ifPresent(r -> checkLimits(r, now));
            Optional<AuthAccount> account = accounts.findByLogin(email);
            UUID id = existing.map(Reset::id).orElseGet(UUID::randomUUID);
            SendWindow window = existing.map(Reset::window).orElseGet(() -> SendWindow.fresh(now)).sent(now);
            String code = codes.next();
            jdbc.sql("""
                    INSERT INTO password_resets (id, email, account_id, code_hash, expires_at, attempts,
                        last_sent_at, window_started_at, sends_in_window)
                    VALUES (:id, :email, :account, :code, :expires, 0, :sent, :window, :sends)
                    ON CONFLICT (id) DO UPDATE SET account_id = EXCLUDED.account_id,
                        code_hash = EXCLUDED.code_hash, expires_at = EXCLUDED.expires_at, attempts = 0,
                        last_sent_at = EXCLUDED.last_sent_at, window_started_at = EXCLUDED.window_started_at,
                        sends_in_window = EXCLUDED.sends_in_window""")
                    .param("id", id).param("email", email)
                    .param("account", account.map(a -> UUID.fromString(a.id())).orElse(null))
                    .param("code", passwordEncoder.encode(code))
                    .param("expires", Timestamp.from(now.plus(props.codes().codeTtl())))
                    .param("sent", Timestamp.from(window.lastSentAt()))
                    .param("window", Timestamp.from(window.windowStartedAt()))
                    .param("sends", window.sendsInWindow()).update();
            // If sending fails, the exception rolls the transaction back: nothing is stored.
            account.ifPresent(a -> emailSender.sendPasswordResetCode(email, a.username(), code, props.codes().codeTtl()));
            log.info("Password reset requested: email={} reset={} account={}",
                    LogValues.maskEmail(email), id, account.isPresent());
            return codeSent(id, email);
        });
    }

    /** Emails a new code with a fresh expiry; the previous code stops working. */
    public CodeSent resend(UUID resetId) {
        return tx.execute(status -> {
            Reset r = lock(resetId);
            Instant now = now();
            checkLimits(r, now);
            Optional<AuthAccount> account = Optional.ofNullable(r.accountId()).flatMap(registry::findById);
            SendWindow window = r.window().sent(now);
            String code = codes.next();
            jdbc.sql("""
                    UPDATE password_resets SET code_hash = :code, expires_at = :expires, attempts = 0,
                        last_sent_at = :sent, window_started_at = :window, sends_in_window = :sends
                    WHERE id = :id""")
                    .param("code", passwordEncoder.encode(code))
                    .param("expires", Timestamp.from(now.plus(props.codes().codeTtl())))
                    .param("sent", Timestamp.from(window.lastSentAt()))
                    .param("window", Timestamp.from(window.windowStartedAt()))
                    .param("sends", window.sendsInWindow()).param("id", resetId).update();
            account.ifPresent(a -> emailSender.sendPasswordResetCode(r.email(), a.username(), code,
                    props.codes().codeTtl()));
            log.info("Password reset code resent: email={} reset={}", LogValues.maskEmail(r.email()), resetId);
            return codeSent(resetId, r.email());
        });
    }

    /**
     * Step 2: sets the new password if the code is right and hasn't expired, then signs in. 401 if
     * the account is gone, 403 (password unchanged) if it was locked.
     */
    public SignedIn confirm(UUID resetId, String code, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > LoginService.MAX_PASSWORD_BYTES) {
            throw new InvalidFieldException("newPassword", "must be at most " + LoginService.MAX_PASSWORD_BYTES + " bytes");
        }
        Object outcome = tx.execute(status -> {
            Reset r = lock(resetId);
            if (!now().isBefore(r.expiresAt())) {
                log.info("Password reset code expired: reset={}", resetId);
                throw new CodeExpiredException();
            }
            // No account: compare anyway (same time taken) and never accept.
            boolean matches = passwordEncoder.matches(code, r.codeHash());
            if (!matches || r.accountId() == null) {
                int remaining = props.codes().maxAttempts() - (r.attempts() + 1);
                if (remaining <= 0) {
                    delete(resetId);
                    log.warn("Password reset discarded after too many wrong codes: email={} reset={}",
                            LogValues.maskEmail(r.email()), resetId);
                } else {
                    jdbc.sql("UPDATE password_resets SET attempts = attempts + 1 WHERE id = :id")
                            .param("id", resetId).update();
                    log.info("Password reset wrong code: reset={} attemptsRemaining={}", resetId, remaining);
                }
                // Returned rather than thrown so the attempt is committed.
                return Math.max(remaining, 0);
            }
            AuthAccount account = registry.findById(r.accountId()).orElseThrow(InvalidCredentialsException::new);
            if (account.locked()) {
                log.info("Password reset refused: user={} reason=locked", account.username());
                throw new AccountLockedException(props.lockedMessage());
            }
            registry.changePassword(account.id(), passwordEncoder.encode(newPassword));
            delete(resetId);
            log.info("Password reset: user={}", account.username());
            return account;
        });
        if (outcome instanceof Integer remaining) {
            throw new InvalidCodeException(remaining, START_AGAIN);
        }
        AuthAccount account = (AuthAccount) outcome;
        return new SignedIn(account, tokens.issue(account.id(), account.username()), tokens.ttlSeconds());
    }

    /** A deleted account's waiting resets go with it (in the deleting transaction). */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        jdbc.sql("DELETE FROM password_resets WHERE account_id = :id").param("id", event.userId()).update();
    }

    /** Removes requests whose code expired long enough ago that nobody will resend (needs scheduling on). */
    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    public void deleteExpired() {
        int deleted = jdbc.sql("DELETE FROM password_resets WHERE expires_at < :cutoff")
                .param("cutoff", Timestamp.from(clock.instant().minus(props.codes().keepExpiredFor()))).update();
        if (deleted > 0) {
            log.info("Deleted {} expired password resets", deleted);
        }
    }

    private Reset lock(UUID id) {
        return jdbc.sql("SELECT * FROM password_resets WHERE id = :id FOR UPDATE").param("id", id)
                .query(PasswordResets::reset).optional().orElseThrow(PasswordResetNotFoundException::new);
    }

    private void delete(UUID id) {
        jdbc.sql("DELETE FROM password_resets WHERE id = :id").param("id", id).update();
    }

    private void checkLimits(Reset r, Instant now) {
        String limit = r.window().limitReached(now, props.codes());
        if ("cooldown".equals(limit)) {
            log.info("Password reset code not sent (cooldown): email={}", LogValues.maskEmail(r.email()));
        } else if ("hourly".equals(limit)) {
            log.warn("Password reset code not sent (hourly limit reached): email={}", LogValues.maskEmail(r.email()));
        }
        r.window().check(now, props.codes());
    }

    private CodeSent codeSent(UUID id, String email) {
        return new CodeSent(id, CodeSent.maskEmail(email), props.codes().codeTtl().toSeconds(),
                props.codes().resendCooldown().toSeconds());
    }

    private static Reset reset(ResultSet rs, int row) throws SQLException {
        UUID account = rs.getObject("account_id", UUID.class);
        return new Reset(rs.getObject("id", UUID.class), rs.getString("email"),
                account == null ? null : account.toString(), rs.getString("code_hash"),
                rs.getTimestamp("expires_at").toInstant(), rs.getInt("attempts"),
                new SendWindow(rs.getTimestamp("last_sent_at").toInstant(),
                        rs.getTimestamp("window_started_at").toInstant(), rs.getInt("sends_in_window")));
    }

    /** The clock at the database's precision (Postgres keeps microseconds and rounds the rest). */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
