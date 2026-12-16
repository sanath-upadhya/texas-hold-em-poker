package io.github.sanathupadhya.auth.signup;

import io.github.sanathupadhya.auth.AccessTokens;
import io.github.sanathupadhya.auth.AccountRegistry;
import io.github.sanathupadhya.auth.AuthAccount;
import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.CodeExpiredException;
import io.github.sanathupadhya.auth.CodeSent;
import io.github.sanathupadhya.auth.InvalidCodeException;
import io.github.sanathupadhya.auth.LoginService;
import io.github.sanathupadhya.auth.NewAccount;
import io.github.sanathupadhya.auth.RegistrationNotFoundException;
import io.github.sanathupadhya.auth.SignUpHook;
import io.github.sanathupadhya.auth.SignedIn;
import io.github.sanathupadhya.auth.codes.SendWindow;
import io.github.sanathupadhya.auth.codes.VerificationCodes;
import io.github.sanathupadhya.auth.mail.VerificationEmailSender;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.LogValues;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Two-step sign-up: {@link #start} keeps the details in {@code pending_registrations} and emails a
 * 6-digit code; {@link #verify} creates the account ({@link AccountRegistry#create}) only if the code
 * is right and still valid, and signs it in.
 *
 * <p>Rules ({@code auth.codes}): a code works for {@code code-ttl} (10 min); a resend sends a new code
 * with a fresh expiry and the old one stops working; after {@code max-attempts} (5) wrong codes the
 * sign-up is thrown away; one address gets at most one email per {@code resend-cooldown} (60 s) and
 * {@code max-sends-per-hour} (5). Signing up again with the same address updates the waiting one.
 */
public class SignUps {

    private static final Logger log = LoggerFactory.getLogger(SignUps.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> DETAILS = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AccountRegistry registry;
    private final List<SignUpHook> hooks;
    private final PasswordEncoder passwordEncoder;
    private final VerificationCodes codes;
    private final VerificationEmailSender emailSender;
    private final AccessTokens tokens;
    private final AuthProperties.Codes props;
    private final Clock clock;

    public SignUps(JdbcClient jdbc, TransactionTemplate tx, AccountRegistry registry, List<SignUpHook> hooks,
                   PasswordEncoder passwordEncoder, VerificationCodes codes, VerificationEmailSender emailSender,
                   AccessTokens tokens, AuthProperties.Codes props, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.registry = registry;
        this.hooks = List.copyOf(hooks);
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.emailSender = emailSender;
        this.tokens = tokens;
        this.props = props;
        this.clock = clock;
    }

    private record Pending(UUID id, String username, String email, String passwordHash, String codeHash,
                           Instant expiresAt, int attempts, SendWindow window, Map<String, String> details) {
    }

    /**
     * Step 1: checks the details, keeps them and emails a code. If sending fails nothing is kept
     * (503).
     *
     * @param details whatever the app wants back at {@link AccountRegistry#create} (terms, invites, ...)
     */
    public CodeSent start(String rawUsername, String rawEmail, String password, Map<String, String> details) {
        String username = rawUsername.trim();
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (password.getBytes(StandardCharsets.UTF_8).length > LoginService.MAX_PASSWORD_BYTES) {
            throw new InvalidFieldException("password", "must be at most " + LoginService.MAX_PASSWORD_BYTES + " bytes");
        }
        Map<String, String> kept = details == null ? Map.of() : Map.copyOf(details);
        return tx.execute(status -> {
            registry.ensureAvailable(username, email);
            hooks.forEach(h -> h.check(username, email, kept));
            Instant now = now();
            Optional<Pending> existing = jdbc.sql("""
                    SELECT * FROM pending_registrations WHERE lower(email) = lower(:email) FOR UPDATE""")
                    .param("email", email).query(SignUps::pending).optional();
            existing.ifPresent(p -> checkLimits(p, now));
            UUID id = existing.map(Pending::id).orElseGet(UUID::randomUUID);
            SendWindow window = existing.map(Pending::window).orElseGet(() -> SendWindow.fresh(now)).sent(now);
            String code = codes.next();
            jdbc.sql("""
                    INSERT INTO pending_registrations (id, username, email, password_hash, code_hash, expires_at,
                        attempts, last_sent_at, window_started_at, sends_in_window, details)
                    VALUES (:id, :username, :email, :password, :code, :expires, 0, :sent, :window, :sends,
                        CAST(:details AS jsonb))
                    ON CONFLICT (id) DO UPDATE SET username = EXCLUDED.username,
                        password_hash = EXCLUDED.password_hash, code_hash = EXCLUDED.code_hash,
                        expires_at = EXCLUDED.expires_at, attempts = 0, last_sent_at = EXCLUDED.last_sent_at,
                        window_started_at = EXCLUDED.window_started_at,
                        sends_in_window = EXCLUDED.sends_in_window, details = EXCLUDED.details""")
                    .param("id", id).param("username", username).param("email", email)
                    .param("password", passwordEncoder.encode(password)).param("code", passwordEncoder.encode(code))
                    .param("expires", Timestamp.from(now.plus(props.codeTtl())))
                    .param("sent", Timestamp.from(window.lastSentAt()))
                    .param("window", Timestamp.from(window.windowStartedAt()))
                    .param("sends", window.sendsInWindow())
                    .param("details", JSON.writeValueAsString(kept))
                    .update();
            // If sending fails, the exception rolls the transaction back: nothing is stored.
            emailSender.sendCode(email, username, code, props.codeTtl());
            log.info("Sign-up started: user={} email={} registration={}", username, LogValues.maskEmail(email), id);
            return codeSent(id, email);
        });
    }

    /** Step 2: creates the account if the code is right and hasn't expired, and signs it in. */
    public SignedIn verify(UUID registrationId, String code) {
        Object outcome = tx.execute(status -> {
            Pending p = lock(registrationId);
            if (!now().isBefore(p.expiresAt())) {
                log.info("Sign-up code expired: user={} registration={}", p.username(), registrationId);
                throw new CodeExpiredException();
            }
            if (!passwordEncoder.matches(code, p.codeHash())) {
                int remaining = props.maxAttempts() - (p.attempts() + 1);
                if (remaining <= 0) {
                    delete(registrationId);
                    log.warn("Sign-up discarded after too many wrong codes: user={} email={} registration={}",
                            p.username(), LogValues.maskEmail(p.email()), registrationId);
                } else {
                    jdbc.sql("UPDATE pending_registrations SET attempts = attempts + 1 WHERE id = :id")
                            .param("id", registrationId).update();
                    log.info("Sign-up wrong code: user={} registration={} attemptsRemaining={}",
                            p.username(), registrationId, remaining);
                }
                // Returned rather than thrown so the attempt is committed.
                return Math.max(remaining, 0);
            }
            AuthAccount account = registry.create(new NewAccount(p.username(), p.email(), p.passwordHash(), p.details()));
            hooks.forEach(h -> h.created(account, p.email(), p.details()));
            delete(registrationId);
            return account;
        });
        if (outcome instanceof Integer remaining) {
            throw new InvalidCodeException(remaining, "Too many incorrect codes. Please register again.");
        }
        AuthAccount account = (AuthAccount) outcome;
        return new SignedIn(account, tokens.issue(account.id(), account.username()), tokens.ttlSeconds());
    }

    /** Emails a new code with a fresh expiry; the previous code stops working. */
    public CodeSent resend(UUID registrationId) {
        return tx.execute(status -> {
            Pending p = lock(registrationId);
            Instant now = now();
            checkLimits(p, now);
            SendWindow window = p.window().sent(now);
            String code = codes.next();
            jdbc.sql("""
                    UPDATE pending_registrations SET code_hash = :code, expires_at = :expires, attempts = 0,
                        last_sent_at = :sent, window_started_at = :window, sends_in_window = :sends
                    WHERE id = :id""")
                    .param("code", passwordEncoder.encode(code))
                    .param("expires", Timestamp.from(now.plus(props.codeTtl())))
                    .param("sent", Timestamp.from(window.lastSentAt()))
                    .param("window", Timestamp.from(window.windowStartedAt()))
                    .param("sends", window.sendsInWindow()).param("id", registrationId).update();
            emailSender.sendCode(p.email(), p.username(), code, props.codeTtl());
            log.info("Sign-up code resent: user={} registration={}", p.username(), registrationId);
            return codeSent(registrationId, p.email());
        });
    }

    /** Removes sign-ups whose code expired long enough ago that nobody will resend (needs scheduling on). */
    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    public void deleteExpired() {
        int deleted = jdbc.sql("DELETE FROM pending_registrations WHERE expires_at < :cutoff")
                .param("cutoff", Timestamp.from(clock.instant().minus(props.keepExpiredFor()))).update();
        if (deleted > 0) {
            log.info("Deleted {} expired pending registrations", deleted);
        }
    }

    private Pending lock(UUID id) {
        return jdbc.sql("SELECT * FROM pending_registrations WHERE id = :id FOR UPDATE").param("id", id)
                .query(SignUps::pending).optional().orElseThrow(RegistrationNotFoundException::new);
    }

    private void delete(UUID id) {
        jdbc.sql("DELETE FROM pending_registrations WHERE id = :id").param("id", id).update();
    }

    private void checkLimits(Pending p, Instant now) {
        String limit = p.window().limitReached(now, props);
        if ("cooldown".equals(limit)) {
            log.info("Sign-up code not sent (cooldown): email={}", LogValues.maskEmail(p.email()));
        } else if ("hourly".equals(limit)) {
            log.warn("Sign-up code not sent (hourly limit reached): email={}", LogValues.maskEmail(p.email()));
        }
        p.window().check(now, props);
    }

    private CodeSent codeSent(UUID id, String email) {
        return new CodeSent(id, CodeSent.maskEmail(email), props.codeTtl().toSeconds(),
                props.resendCooldown().toSeconds());
    }

    private static Pending pending(ResultSet rs, int row) throws SQLException {
        String details = rs.getString("details");
        return new Pending(rs.getObject("id", UUID.class), rs.getString("username"), rs.getString("email"),
                rs.getString("password_hash"), rs.getString("code_hash"),
                rs.getTimestamp("expires_at").toInstant(), rs.getInt("attempts"),
                new SendWindow(rs.getTimestamp("last_sent_at").toInstant(),
                        rs.getTimestamp("window_started_at").toInstant(), rs.getInt("sends_in_window")),
                details == null ? Map.of() : JSON.readValue(details, DETAILS));
    }

    /** The clock at the database's precision (Postgres keeps microseconds and rounds the rest). */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
