package io.github.sanathupadhya.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AuthPropertiesTest {

    private static final String GOOD_SECRET = "x".repeat(32);

    @Test
    void fillsInDefaults() {
        AuthProperties props = new AuthProperties(GOOD_SECRET, null, null, null, null, null, null, null);
        assertThat(props.issuer()).isEqualTo("app");
        assertThat(props.tokenTtl()).isEqualTo(Duration.ofHours(4));
        assertThat(props.web()).isTrue();
        assertThat(props.lockedMessage()).isEqualTo("This account is locked.");
        assertThat(props.loginLimit()).isEqualTo(
                new AuthProperties.LoginLimit(true, 10, 30, Duration.ofMinutes(15), ""));
    }

    @Test
    void refusesAMissingOrShortSecret() {
        assertThatThrownBy(() -> new AuthProperties(null, null, null, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("openssl rand");
        assertThatThrownBy(() -> new AuthProperties("", null, null, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthProperties("x".repeat(31), null, null, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesBadTtlOrLimits() {
        assertThatThrownBy(() -> new AuthProperties(GOOD_SECRET, null, Duration.ZERO, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthProperties.LoginLimit(null, 0, null, null, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthProperties.LoginLimit(null, null, null, Duration.ofSeconds(-1), null))
                .isInstanceOf(IllegalStateException.class);
    }
}
