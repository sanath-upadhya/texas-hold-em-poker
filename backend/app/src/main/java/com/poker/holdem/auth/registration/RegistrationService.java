package com.poker.holdem.auth.registration;

import com.poker.holdem.auth.AuthService;
import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.PendingRegistrationResponse;
import com.poker.holdem.auth.dto.RegisterRequest;
import com.poker.holdem.invites.Invites;
import com.poker.holdem.legal.LegalTerms;
import com.poker.holdem.persistence.entity.PendingRegistrationEntity;
import com.poker.holdem.persistence.repository.PendingRegistrationRepository;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.LogValues;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Two-step registration: {@link #start} emails a 6-digit code, {@link #verify} creates the
 * account only if the code is right and still valid.
 *
 * <p>Rules: a code is valid for {@code codeTtl} (10 minutes) from when it was sent. A resend sends
 * a new code with a fresh expiry and the old code stops working. After {@code maxAttempts} (5)
 * wrong codes the pending registration is discarded. Emails to one address are limited to one per
 * {@code resendCooldown} (60 s) and {@code maxSendsPerHour} (5).
 */
@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);
    private static final Duration SEND_WINDOW = Duration.ofHours(1);
    static final int MAX_PASSWORD_BYTES = 72;

    private final PendingRegistrationRepository pending;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final VerificationCodes codes;
    private final VerificationEmailSender emailSender;
    private final RegistrationProperties props;
    private final Invites invites;
    private final Clock clock;

    public RegistrationService(PendingRegistrationRepository pending, AuthService authService,
                               PasswordEncoder passwordEncoder, VerificationCodes codes,
                               VerificationEmailSender emailSender, RegistrationProperties props,
                               Invites invites, Clock clock) {
        this.pending = pending;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.emailSender = emailSender;
        this.props = props;
        this.invites = invites;
        this.clock = clock;
    }

    /**
     * Step 1: checks the details, stores them as a pending registration and emails a code.
     * Registering again with the same email updates that pending registration (and sends a new
     * code, subject to the sending limits).
     */
    @Transactional
    public PendingRegistrationResponse start(RegisterRequest request, String ipHash) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidFieldException("password", "must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        authService.ensureAvailable(username, email);
        String inviteCode = blankToNull(request.inviteCode());
        if (inviteCode != null && invites.lookup(inviteCode).isEmpty()) {
            throw new InvalidFieldException("inviteCode", "No invite with that code. Check it, or leave it empty.");
        }

        Instant now = clock.instant();
        PendingRegistrationEntity registration = pending.findByEmailForUpdate(email)
                .orElseGet(() -> new PendingRegistrationEntity(UUID.randomUUID(), email, now));
        checkSendingLimits(registration, now);
        registration.update(username, passwordEncoder.encode(request.password()));
        registration.acceptedTerms(LegalTerms.VERSION, now);
        registration.signedUpFrom(inviteCode != null || request.tableInviteCode() != null ? ipHash : null);
        registration.invitedWith(inviteCode == null ? null : Invites.normalize(inviteCode),
                blankToNull(request.tableInviteCode()) == null ? null : Invites.normalize(request.tableInviteCode()));
        PendingRegistrationResponse response = sendNewCode(registration, now);
        log.info("Sign-up started: user={} email={} registration={}",
                username, LogValues.maskEmail(email), registration.getId());
        return response;
    }

    /** Step 2: creates the account if the code is right and hasn't expired. */
    @Transactional(noRollbackFor = InvalidCodeException.class)
    public AuthResponse verify(UUID registrationId, String code) {
        PendingRegistrationEntity registration = pending.findByIdForUpdate(registrationId)
                .orElseThrow(RegistrationNotFoundException::new);

        if (!clock.instant().isBefore(registration.getExpiresAt())) {
            log.info("Sign-up code expired: user={} registration={}",
                    registration.getUsername(), registrationId);
            throw new CodeExpiredException();
        }
        if (!passwordEncoder.matches(code, registration.getCodeHash())) {
            int remaining = props.maxAttempts() - registration.recordFailedAttempt();
            if (remaining <= 0) {
                pending.delete(registration);
                log.warn("Sign-up discarded after too many wrong codes: user={} email={} registration={}",
                        registration.getUsername(), LogValues.maskEmail(registration.getEmail()), registrationId);
            } else {
                log.info("Sign-up wrong code: user={} registration={} attemptsRemaining={}",
                        registration.getUsername(), registrationId, remaining);
            }
            // Committed despite the exception (noRollbackFor), so attempts are counted.
            throw new InvalidCodeException(Math.max(remaining, 0));
        }

        // Re-checks that the username and email are still free, then creates the user.
        AuthResponse response = authService.createAccount(
                registration.getUsername(), registration.getEmail(), registration.getPasswordHash(),
                registration.getTermsVersion(), registration.getTermsAcceptedAt());
        invites.recordSignUp(response.user().id(), registration.getInviteCode(), registration.getTableInviteCode(),
                registration.getSignupIpHash());
        pending.delete(registration);
        return response;
    }

    /** Emails a new code with a fresh expiry; the previous code stops working. */
    @Transactional
    public PendingRegistrationResponse resend(UUID registrationId) {
        PendingRegistrationEntity registration = pending.findByIdForUpdate(registrationId)
                .orElseThrow(RegistrationNotFoundException::new);
        Instant now = clock.instant();
        checkSendingLimits(registration, now);
        PendingRegistrationResponse response = sendNewCode(registration, now);
        log.info("Sign-up code resent: user={} registration={}", registration.getUsername(), registrationId);
        return response;
    }

    /** Removes registrations whose code expired long enough ago that nobody will resend. */
    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    @Transactional
    public void deleteExpired() {
        int deleted = pending.deleteExpiredBefore(clock.instant().minus(props.keepExpiredFor()));
        if (deleted > 0) {
            log.info("Deleted {} expired pending registrations", deleted);
        }
    }

    private void checkSendingLimits(PendingRegistrationEntity registration, Instant now) {
        if (registration.getLastSentAt() == null) {
            return; // new registration, nothing sent yet
        }
        Instant cooldownEnds = registration.getLastSentAt().plus(props.resendCooldown());
        if (now.isBefore(cooldownEnds)) {
            log.info("Sign-up code not sent (cooldown): email={}", LogValues.maskEmail(registration.getEmail()));
            throw new TooManyRequestsException("Please wait before requesting another code.",
                    secondsUntil(now, cooldownEnds));
        }
        Instant windowEnds = registration.getWindowStartedAt().plus(SEND_WINDOW);
        if (now.isBefore(windowEnds) && registration.getSendsInWindow() >= props.maxSendsPerHour()) {
            log.warn("Sign-up code not sent (hourly limit reached): email={}",
                    LogValues.maskEmail(registration.getEmail()));
            throw new TooManyRequestsException("Too many codes requested. Please try again later.",
                    secondsUntil(now, windowEnds));
        }
    }

    private PendingRegistrationResponse sendNewCode(PendingRegistrationEntity registration, Instant now) {
        String code = codes.next();
        registration.newCode(passwordEncoder.encode(code), now, now.plus(props.codeTtl()), SEND_WINDOW);
        pending.saveAndFlush(registration);
        // If sending fails, the exception rolls the transaction back: nothing is stored.
        emailSender.sendCode(registration.getEmail(), registration.getUsername(), code, props.codeTtl());
        return new PendingRegistrationResponse(
                registration.getId(),
                maskEmail(registration.getEmail()),
                props.codeTtl().toSeconds(),
                props.resendCooldown().toSeconds());
    }

    private static long secondsUntil(Instant now, Instant then) {
        return Math.max(1, (Duration.between(now, then).toMillis() + 999) / 1000);
    }

    /** {@code alice@example.com} becomes {@code a•••@example.com}. */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "•••";
        }
        return email.charAt(0) + "•••" + email.substring(at);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
