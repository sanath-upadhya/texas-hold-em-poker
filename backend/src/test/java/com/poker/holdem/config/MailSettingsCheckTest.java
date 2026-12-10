package com.poker.holdem.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MailSettingsCheckTest {

    @Test
    void noLoginIsFine() {
        assertThatCode(() -> MailSettingsCheck.check("", "")).doesNotThrowAnyException();
    }

    @Test
    void loginWithPasswordIsFine() {
        assertThatCode(() -> MailSettingsCheck.check("abc@smtp-brevo.com", "key")).doesNotThrowAnyException();
    }

    @Test
    void loginWithoutPasswordRefusesToStart() {
        assertThatThrownBy(() -> MailSettingsCheck.check("abc@smtp-brevo.com", " "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("smtp-password");
    }
}
