package io.github.sanathupadhya.auth.codes;

import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.time.Duration;
import java.time.Instant;

/**
 * The sending limits of one address's code emails: {@code resendCooldown} between two, at most
 * {@code maxSendsPerHour} in an hourly window that starts with its first email.
 *
 * @param lastSentAt null before the first email
 */
public record SendWindow(Instant lastSentAt, Instant windowStartedAt, int sendsInWindow) {

    public static final Duration LENGTH = Duration.ofHours(1);

    /** Before anything was sent. */
    public static SendWindow fresh(Instant now) {
        return new SendWindow(null, now, 0);
    }

    /** Throws 429 ({@code retryAfterSeconds}) if another email may not go yet. */
    public void check(Instant now, AuthProperties.Codes codes) {
        String limit = limitReached(now, codes);
        if ("cooldown".equals(limit)) {
            throw new TooManyRequestsException("Please wait before requesting another code.",
                    secondsUntil(now, lastSentAt.plus(codes.resendCooldown())));
        }
        if ("hourly".equals(limit)) {
            throw new TooManyRequestsException("Too many codes requested. Please try again later.",
                    secondsUntil(now, windowStartedAt.plus(LENGTH)));
        }
    }

    /** Which limit stops another email now: {@code null} (none), {@code cooldown} or {@code hourly}. */
    public String limitReached(Instant now, AuthProperties.Codes codes) {
        if (lastSentAt == null) {
            return null;
        }
        if (now.isBefore(lastSentAt.plus(codes.resendCooldown()))) {
            return "cooldown";
        }
        if (now.isBefore(windowStartedAt.plus(LENGTH)) && sendsInWindow >= codes.maxSendsPerHour()) {
            return "hourly";
        }
        return null;
    }

    /** After one more email at {@code now}: a new window if the old one ended. */
    public SendWindow sent(Instant now) {
        boolean newWindow = !now.isBefore(windowStartedAt.plus(LENGTH));
        return new SendWindow(now, newWindow ? now : windowStartedAt, (newWindow ? 0 : sendsInWindow) + 1);
    }

    private static long secondsUntil(Instant now, Instant then) {
        return Math.max(1, (Duration.between(now, then).toMillis() + 999) / 1000);
    }
}
