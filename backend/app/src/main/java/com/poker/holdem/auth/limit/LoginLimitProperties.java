package com.poker.holdem.auth.limit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.login-limit}: after {@code accountFailures} failed logins for one
 * account, or {@code ipFailures} from one address, within {@code window}, login answers 429 until
 * the window ends. A time-out, not a lock: the account itself is untouched.
 */
@ConfigurationProperties("app.login-limit")
public record LoginLimitProperties(boolean enabled, int accountFailures, int ipFailures, Duration window) {

    public LoginLimitProperties {
        if (accountFailures < 1 || ipFailures < 1) {
            throw new IllegalStateException("app.login-limit failures must be at least 1");
        }
        if (window == null || window.isNegative() || window.isZero()) {
            throw new IllegalStateException("app.login-limit.window must be positive");
        }
    }
}
