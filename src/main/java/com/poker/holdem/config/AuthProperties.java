package com.poker.holdem.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.auth}. The JWT secret is checked at startup so a missing or weak key
 * stops the app instead of producing forgeable tokens.
 */
@ConfigurationProperties("app.auth")
public record AuthProperties(String jwtSecret, Duration tokenTtl, long signupBonusChips) {

    public static final int MIN_SECRET_BYTES = 32;

    public AuthProperties {
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.auth.jwt-secret (env JWT_SECRET) must be set to at least "
                    + MIN_SECRET_BYTES + " bytes. Generate one with: openssl rand -base64 32");
        }
        if (tokenTtl == null || tokenTtl.isNegative() || tokenTtl.isZero()) {
            throw new IllegalStateException("app.auth.token-ttl must be positive");
        }
        if (signupBonusChips < 0) {
            throw new IllegalStateException("app.auth.signup-bonus-chips must not be negative");
        }
    }
}
