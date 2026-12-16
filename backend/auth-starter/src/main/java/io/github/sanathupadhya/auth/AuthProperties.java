package io.github.sanathupadhya.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sign-in, under {@code auth}. The JWT secret is checked at startup, so a missing or weak key stops
 * the app instead of producing forgeable tokens.
 *
 * @param jwtSecret HMAC key that signs the access tokens, at least 32 bytes (required; never commit
 *     a real one: {@code openssl rand -base64 32})
 * @param issuer the tokens' {@code iss} claim; tokens with another are refused (default {@code app})
 * @param tokenTtl how long an access token works (default 4 h)
 * @param lockedMessage what a locked account is told when it signs in (403)
 * @param web whether to serve {@code POST /api/auth/login} (default true)
 * @param loginLimit the failed-login limit
 */
@ConfigurationProperties("auth")
public record AuthProperties(String jwtSecret, String issuer, Duration tokenTtl, String lockedMessage,
                             Boolean web, LoginLimit loginLimit) {

    public static final int MIN_SECRET_BYTES = 32;

    public AuthProperties {
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("auth.jwt-secret must be set to at least " + MIN_SECRET_BYTES
                    + " bytes. Generate one with: openssl rand -base64 32");
        }
        issuer = issuer == null || issuer.isBlank() ? "app" : issuer;
        tokenTtl = tokenTtl == null ? Duration.ofHours(4) : tokenTtl;
        if (tokenTtl.isNegative() || tokenTtl.isZero()) {
            throw new IllegalStateException("auth.token-ttl must be positive");
        }
        lockedMessage = lockedMessage == null || lockedMessage.isBlank()
                ? "This account is locked." : lockedMessage;
        web = web == null || web;
        loginLimit = loginLimit == null ? new LoginLimit(null, null, null, null, null) : loginLimit;
    }

    /**
     * After {@code accountFailures} failed logins for one account, or {@code ipFailures} from one
     * address, within {@code window} (counted from the first failure), login answers 429 until the
     * window ends. A time-out, not a lock: the account itself is untouched.
     *
     * @param enabled default true
     * @param accountFailures default 10
     * @param ipFailures default 30
     * @param window default 15 min
     * @param valkeyUrl where to keep the counts so every server shares them, e.g.
     *     {@code redis://valkey:6379} (needs {@code lettuce-core}); empty = this server's memory
     */
    public record LoginLimit(Boolean enabled, Integer accountFailures, Integer ipFailures, Duration window,
                             String valkeyUrl) {

        public LoginLimit {
            enabled = enabled == null || enabled;
            accountFailures = accountFailures == null ? 10 : accountFailures;
            ipFailures = ipFailures == null ? 30 : ipFailures;
            window = window == null ? Duration.ofMinutes(15) : window;
            valkeyUrl = valkeyUrl == null ? "" : valkeyUrl.trim();
            if (accountFailures < 1 || ipFailures < 1) {
                throw new IllegalStateException("auth.login-limit failures must be at least 1");
            }
            if (window.isNegative() || window.isZero()) {
                throw new IllegalStateException("auth.login-limit.window must be positive");
            }
        }
    }
}
