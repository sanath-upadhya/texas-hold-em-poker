package com.poker.holdem.auth.registration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.registration}.
 *
 * @param codeTtl       how long an emailed code stays valid
 * @param maxAttempts   wrong codes allowed before the pending registration is discarded
 * @param resendCooldown minimum time between two emails to the same address
 * @param maxSendsPerHour codes emailed to one address per hour (registering again counts too)
 * @param keepExpiredFor how long an expired registration is kept (so "Resend" still works)
 * @param mailFrom      the From address of verification emails
 */
@ConfigurationProperties("app.registration")
public record RegistrationProperties(
        Duration codeTtl,
        int maxAttempts,
        Duration resendCooldown,
        int maxSendsPerHour,
        Duration keepExpiredFor,
        String mailFrom) {

    public RegistrationProperties {
        if (codeTtl == null || codeTtl.isNegative() || codeTtl.isZero()) {
            throw new IllegalStateException("app.registration.code-ttl must be positive");
        }
        if (maxAttempts < 1 || maxSendsPerHour < 1) {
            throw new IllegalStateException("app.registration max-attempts and max-sends-per-hour must be >= 1");
        }
        if (resendCooldown == null || resendCooldown.isNegative()) {
            throw new IllegalStateException("app.registration.resend-cooldown must not be negative");
        }
        if (keepExpiredFor == null || keepExpiredFor.isNegative()) {
            throw new IllegalStateException("app.registration.keep-expired-for must not be negative");
        }
        if (mailFrom == null || mailFrom.isBlank()) {
            throw new IllegalStateException("app.registration.mail-from must be set");
        }
    }
}
