package com.poker.holdem.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AuthPropertiesTest {

    private static final String GOOD_SECRET = "x".repeat(32);

    @Test
    void acceptsValidSettings() {
        assertDoesNotThrow(() -> new AuthProperties(GOOD_SECRET, Duration.ofHours(4), 50_000));
    }

    @Test
    void rejectsMissingOrShortSecret() {
        assertThrows(IllegalStateException.class, () -> new AuthProperties(null, Duration.ofHours(4), 0));
        assertThrows(IllegalStateException.class, () -> new AuthProperties("", Duration.ofHours(4), 0));
        assertThrows(IllegalStateException.class, () -> new AuthProperties("x".repeat(31), Duration.ofHours(4), 0));
    }

    @Test
    void rejectsBadTtlOrBonus() {
        assertThrows(IllegalStateException.class, () -> new AuthProperties(GOOD_SECRET, Duration.ZERO, 0));
        assertThrows(IllegalStateException.class, () -> new AuthProperties(GOOD_SECRET, Duration.ofHours(4), -1));
    }
}
