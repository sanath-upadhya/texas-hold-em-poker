package com.poker.holdem.auth.registration;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Sends verification emails over SMTP (Mailpit locally, a real provider in production). */
@Component
public class SmtpVerificationEmailSender implements VerificationEmailSender {

    private final JavaMailSender mailSender;
    private final RegistrationProperties props;

    public SmtpVerificationEmailSender(JavaMailSender mailSender, RegistrationProperties props) {
        this.mailSender = mailSender;
        this.props = props;
    }

    @Override
    public void sendCode(String to, String username, String code, Duration validFor) {
        long minutes = validFor.toMinutes();
        String text = """
                Hi %s,

                Your Hold'em verification code is: %s

                It expires in %d minutes. If you didn't try to create an account, you can ignore this email.
                """.formatted(username, code, minutes);
        String html = """
                <div style="font-family:system-ui,sans-serif;max-width:480px;margin:0 auto;padding:24px;color:#111827">
                  <p>Hi %s,</p>
                  <p>Your Hold'em verification code is:</p>
                  <p style="font-size:32px;font-weight:700;letter-spacing:8px;margin:16px 0">%s</p>
                  <p>It expires in %d minutes.</p>
                  <p style="color:#6b7280;font-size:14px">If you didn't try to create an account, you can ignore this email.</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(username), code, minutes);
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(props.mailFrom());
            helper.setTo(to);
            helper.setSubject("Your Hold'em verification code: " + code);
            helper.setText(text, html);
            mailSender.send(message);
        } catch (MailException | MessagingException e) {
            throw new EmailDeliveryException(e);
        }
    }
}
