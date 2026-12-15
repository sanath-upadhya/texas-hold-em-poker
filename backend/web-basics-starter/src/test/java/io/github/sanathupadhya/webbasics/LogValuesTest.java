package io.github.sanathupadhya.webbasics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogValuesTest {

    @Test
    void masksEmails() {
        assertThat(LogValues.maskEmail("alice@example.com")).isEqualTo("a***@example.com");
        assertThat(LogValues.maskEmail("@example.com")).isEqualTo("***");
        assertThat(LogValues.maskEmail(null)).isEqualTo("-");
    }

    @Test
    void loginNamesKeepUsernamesAndMaskEmails() {
        assertThat(LogValues.loginName("alice")).isEqualTo("alice");
        assertThat(LogValues.loginName("Alice@Example.com")).isEqualTo("A***@Example.com");
    }

    @Test
    void loginNamesCannotForgeLogLines() {
        assertThat(LogValues.loginName("bob\nERROR fake")).isEqualTo("bob?ERROR fake");
        assertThat(LogValues.loginName("x".repeat(100))).hasSize(65).endsWith("…");
    }
}
