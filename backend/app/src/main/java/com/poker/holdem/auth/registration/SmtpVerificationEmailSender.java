package com.poker.holdem.auth.registration;

import com.poker.holdem.metrics.AppMetrics;
import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.EmailDeliveryException;
import io.github.sanathupadhya.auth.mail.VerificationEmailSender;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * The game's code emails over SMTP (Mailpit locally, Brevo in production), in place of auth-starter's
 * own sender: Hold'em wording and the {@code holdem.emails} metric. From = {@code auth.mail.from}.
 */
@Component
public class SmtpVerificationEmailSender implements VerificationEmailSender {

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpVerificationEmailSender(JavaMailSender mailSender, AuthProperties props) {
        if (props.mail().from() == null) {
            throw new IllegalStateException("auth.mail.from (env MAIL_FROM) must be set");
        }
        this.mailSender = mailSender;
        this.from = props.mail().from();
    }

    @Override
    public void sendCode(String to, String username, String code, Duration validFor) {
        send("verification", to, username, code, validFor, "Your Hold'em verification code: ",
                "Your Hold'em verification code is:",
                "If you didn't try to create an account, you can ignore this email.");
    }

    @Override
    public void sendPasswordResetCode(String to, String username, String code, Duration validFor) {
        send("password_reset", to, username, code, validFor, "Your Hold'em password reset code: ",
                "Your Hold'em password reset code is:",
                "If you didn't ask to reset your password, you can ignore this email. Your password stays the same.");
    }

    private void send(String kind, String to, String username, String code, Duration validFor, String subject,
                      String intro, String ignoreNote) {
        long minutes = validFor.toMinutes();
        String text = """
                Hi %s,

                %s %s

                It expires in %d minutes. %s
                """.formatted(username, intro, code, minutes, ignoreNote);
        String html = """
                <div style="font-family:system-ui,sans-serif;max-width:480px;margin:0 auto;padding:24px;color:#111827">
                  <p>Hi %s,</p>
                  <p>%s</p>
                  <p style="font-size:32px;font-weight:700;letter-spacing:8px;margin:16px 0">%s</p>
                  <p>It expires in %d minutes.</p>
                  <p style="color:#6b7280;font-size:14px">%s</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(username), HtmlUtils.htmlEscape(intro), code, minutes,
                        HtmlUtils.htmlEscape(ignoreNote));
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject + code);
            helper.setText(text, html);
            mailSender.send(message);
            AppMetrics.email(kind, true);
        } catch (MailException | MessagingException e) {
            AppMetrics.email(kind, false);
            throw new EmailDeliveryException(e);
        }
    }
}
