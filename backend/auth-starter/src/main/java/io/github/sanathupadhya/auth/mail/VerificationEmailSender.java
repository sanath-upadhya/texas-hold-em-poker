package io.github.sanathupadhya.auth.mail;

import io.github.sanathupadhya.auth.EmailDeliveryException;
import java.time.Duration;

/**
 * Sends the emailed 6-digit codes. The starter's {@link SmtpVerificationEmailSender} is used unless
 * the app has its own bean (its own wording, or another way to send).
 */
public interface VerificationEmailSender {

    /** @throws EmailDeliveryException if the email couldn't be handed to the mail server */
    void sendCode(String to, String username, String code, Duration validFor);

    /** @throws EmailDeliveryException if the email couldn't be handed to the mail server */
    void sendPasswordResetCode(String to, String username, String code, Duration validFor);
}
