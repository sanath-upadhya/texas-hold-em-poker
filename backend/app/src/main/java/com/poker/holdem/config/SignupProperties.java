package com.poker.holdem.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The game's own sign-up setting under {@code app.auth}: chips a new account starts with. The
 * sign-in settings (JWT secret, token lifetime, login limit) are auth-starter's {@code auth.*}.
 */
@ConfigurationProperties("app.auth")
public record SignupProperties(long signupBonusChips) {

    public SignupProperties {
        if (signupBonusChips < 0) {
            throw new IllegalStateException("app.auth.signup-bonus-chips must not be negative");
        }
    }
}
