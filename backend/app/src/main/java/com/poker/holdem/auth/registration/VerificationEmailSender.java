package com.poker.holdem.auth.registration;

import java.time.Duration;

/** Sends the emailed 6-digit codes (sign-up and password reset). Tests replace this with a recorder. */
public interface VerificationEmailSender {

    /**
     * @throws EmailDeliveryException if the email could not be handed to the mail server
     */
    void sendCode(String to, String username, String code, Duration validFor);

    /**
     * @throws EmailDeliveryException if the email could not be handed to the mail server
     */
    void sendPasswordResetCode(String to, String username, String code, Duration validFor);
}
