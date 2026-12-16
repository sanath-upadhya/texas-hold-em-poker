package io.github.sanathupadhya.auth.mail;

import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.EmailDeliveryException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.web.util.HtmlUtils;

/** Code emails over SMTP (Spring's {@code spring.mail.*}), plain text and HTML, from {@code auth.mail}. */
public class SmtpVerificationEmailSender implements VerificationEmailSender {

    private final JavaMailSender mailSender;
    private final AuthProperties.Mail mail;

    public SmtpVerificationEmailSender(JavaMailSender mailSender, AuthProperties.Mail mail) {
        if (mail.from() == null) {
            throw new IllegalStateException("auth.mail.from must be set to send code emails, "
                    + "e.g. My App <no-reply@example.com>");
        }
        this.mailSender = mailSender;
        this.mail = mail;
    }

    @Override
    public void sendCode(String to, String username, String code, Duration validFor) {
        send(to, username, code, validFor, "Your " + mail.appName() + " verification code: ",
                "Your " + mail.appName() + " verification code is:",
                "If you didn't try to create an account, you can ignore this email.");
    }

    @Override
    public void sendPasswordResetCode(String to, String username, String code, Duration validFor) {
        send(to, username, code, validFor, "Your " + mail.appName() + " password reset code: ",
                "Your " + mail.appName() + " password reset code is:",
                "If you didn't ask to reset your password, you can ignore this email. Your password stays the same.");
    }

    private void send(String to, String username, String code, Duration validFor, String subject, String intro,
                      String ignoreNote) {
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
            helper.setFrom(mail.from());
            helper.setTo(to);
            helper.setSubject(subject + code);
            helper.setText(text, html);
            mailSender.send(message);
        } catch (MailException | MessagingException e) {
            throw new EmailDeliveryException(e);
        }
    }
}
