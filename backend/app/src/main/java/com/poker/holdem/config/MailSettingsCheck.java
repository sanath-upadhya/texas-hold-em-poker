package com.poker.holdem.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Refuses to start with an SMTP username but no password: the app would come up looking fine, and
 * every registration and password reset would then fail when the mail server refuses to send. In
 * production this means the SMTP key file is missing (docs/operations.md, Email).
 */
@Component
public class MailSettingsCheck {

    public MailSettingsCheck(@Value("${spring.mail.username:}") String username,
                             @Value("${spring.mail.password:}") String password) {
        check(username, password);
    }

    static void check(String username, String password) {
        if (!username.isBlank() && password.isBlank()) {
            throw new IllegalStateException("spring.mail.username (MAIL_USERNAME) is set but the SMTP password "
                    + "is empty. In production put the SMTP key in /etc/holdem/mail/smtp-password and deploy "
                    + "again (docs/operations.md, Email); locally leave MAIL_USERNAME empty for Mailpit.");
        }
    }
}
