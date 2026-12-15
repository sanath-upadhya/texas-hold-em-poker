package com.poker.holdem.auth.reset;

import com.poker.holdem.auth.AuthService;
import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.PasswordResetResponse;
import com.poker.holdem.auth.registration.CodeExpiredException;
import com.poker.holdem.auth.registration.InvalidCodeException;
import com.poker.holdem.auth.registration.RegistrationProperties;
import com.poker.holdem.auth.registration.VerificationCodes;
import com.poker.holdem.auth.registration.VerificationEmailSender;
import com.poker.holdem.persistence.entity.PasswordResetEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.PasswordResetRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.LogValues;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Forgot password: {@link #start} emails a 6-digit code to the account's address, {@link #confirm}
 * sets the new password if the code is right and still valid, and logs the user in.
 *
 * <p>Same rules and limits as sign-up codes ({@code app.registration}): a code lasts 10 minutes, a
 * resend replaces it, 5 wrong codes discard the request, and one address gets at most one email
 * per 60 s and 5 per hour.
 *
 * <p>An address with no account is handled the same way (a request is stored and counted against
 * the limits) except that nothing is emailed and no code matches, so the answers don't reveal
 * which addresses have accounts.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final Duration SEND_WINDOW = Duration.ofHours(1);
    private static final int MAX_PASSWORD_BYTES = 72;
    private static final String START_AGAIN = "Too many incorrect codes. Please start again.";

    private final PasswordResetRepository resets;
    private final UserRepository users;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final VerificationCodes codes;
    private final VerificationEmailSender emailSender;
    private final RegistrationProperties props;
    private final Clock clock;

    public PasswordResetService(PasswordResetRepository resets, UserRepository users,
                                AuthService authService, PasswordEncoder passwordEncoder,
                                VerificationCodes codes, VerificationEmailSender emailSender,
                                RegistrationProperties props, Clock clock) {
        this.resets = resets;
        this.users = users;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.emailSender = emailSender;
        this.props = props;
        this.clock = clock;
    }

    /** Step 1: emails a code if an account has this address. Asking again sends a new code. */
    @Transactional
    public PasswordResetResponse start(String rawEmail) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        Instant now = clock.instant();
        PasswordResetEntity reset = resets.findByEmailForUpdate(email)
                .orElseGet(() -> new PasswordResetEntity(UUID.randomUUID(), email, now));
        checkSendingLimits(reset, now);
        Optional<UserEntity> user = users.findByEmailIgnoreCase(email);
        reset.setUserId(user.map(UserEntity::getId).orElse(null));
        PasswordResetResponse response = sendNewCode(reset, user, now);
        log.info("Password reset requested: email={} reset={} account={}",
                LogValues.maskEmail(email), reset.getId(), user.isPresent());
        return response;
    }

    /** Emails a new code with a fresh expiry; the previous code stops working. */
    @Transactional
    public PasswordResetResponse resend(UUID resetId) {
        PasswordResetEntity reset = resets.findByIdForUpdate(resetId)
                .orElseThrow(PasswordResetNotFoundException::new);
        Instant now = clock.instant();
        checkSendingLimits(reset, now);
        Optional<UserEntity> user = Optional.ofNullable(reset.getUserId()).flatMap(users::findById);
        PasswordResetResponse response = sendNewCode(reset, user, now);
        log.info("Password reset code resent: email={} reset={}", LogValues.maskEmail(reset.getEmail()), resetId);
        return response;
    }

    /** Step 2: sets the new password if the code is right and hasn't expired, then logs in. */
    @Transactional(noRollbackFor = InvalidCodeException.class)
    public AuthResponse confirm(UUID resetId, String code, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidFieldException("newPassword", "must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        PasswordResetEntity reset = resets.findByIdForUpdate(resetId)
                .orElseThrow(PasswordResetNotFoundException::new);

        if (!clock.instant().isBefore(reset.getExpiresAt())) {
            log.info("Password reset code expired: reset={}", resetId);
            throw new CodeExpiredException();
        }
        // No account: compare anyway (same time taken) and never accept.
        boolean matches = passwordEncoder.matches(code, reset.getCodeHash());
        if (!matches || reset.getUserId() == null) {
            int remaining = props.maxAttempts() - reset.recordFailedAttempt();
            if (remaining <= 0) {
                resets.delete(reset);
                log.warn("Password reset discarded after too many wrong codes: email={} reset={}",
                        LogValues.maskEmail(reset.getEmail()), resetId);
            } else {
                log.info("Password reset wrong code: reset={} attemptsRemaining={}", resetId, remaining);
            }
            // Committed despite the exception (noRollbackFor), so attempts are counted.
            throw new InvalidCodeException(Math.max(remaining, 0), START_AGAIN);
        }

        AuthResponse response = authService.resetPassword(reset.getUserId(), passwordEncoder.encode(newPassword));
        resets.delete(reset);
        return response;
    }

    /** Removes requests whose code expired long enough ago that nobody will resend. */
    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    @Transactional
    public void deleteExpired() {
        int deleted = resets.deleteExpiredBefore(clock.instant().minus(props.keepExpiredFor()));
        if (deleted > 0) {
            log.info("Deleted {} expired password resets", deleted);
        }
    }

    private void checkSendingLimits(PasswordResetEntity reset, Instant now) {
        if (reset.getLastSentAt() == null) {
            return; // new request, nothing sent yet
        }
        Instant cooldownEnds = reset.getLastSentAt().plus(props.resendCooldown());
        if (now.isBefore(cooldownEnds)) {
            log.info("Password reset code not sent (cooldown): email={}", LogValues.maskEmail(reset.getEmail()));
            throw new TooManyRequestsException("Please wait before requesting another code.",
                    secondsUntil(now, cooldownEnds));
        }
        Instant windowEnds = reset.getWindowStartedAt().plus(SEND_WINDOW);
        if (now.isBefore(windowEnds) && reset.getSendsInWindow() >= props.maxSendsPerHour()) {
            log.warn("Password reset code not sent (hourly limit reached): email={}",
                    LogValues.maskEmail(reset.getEmail()));
            throw new TooManyRequestsException("Too many codes requested. Please try again later.",
                    secondsUntil(now, windowEnds));
        }
    }

    private PasswordResetResponse sendNewCode(PasswordResetEntity reset, Optional<UserEntity> user, Instant now) {
        String code = codes.next();
        reset.newCode(passwordEncoder.encode(code), now, now.plus(props.codeTtl()), SEND_WINDOW);
        resets.saveAndFlush(reset);
        // If sending fails, the exception rolls the transaction back: nothing is stored.
        user.ifPresent(u -> emailSender.sendPasswordResetCode(u.getEmail(), u.getUsername(), code, props.codeTtl()));
        return new PasswordResetResponse(
                reset.getId(),
                maskEmail(reset.getEmail()),
                props.codeTtl().toSeconds(),
                props.resendCooldown().toSeconds());
    }

    private static long secondsUntil(Instant now, Instant then) {
        return Math.max(1, (Duration.between(now, then).toMillis() + 999) / 1000);
    }

    /** {@code alice@example.com} becomes {@code a•••@example.com}. */
    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        return at <= 0 ? "•••" : email.charAt(0) + "•••" + email.substring(at);
    }
}
