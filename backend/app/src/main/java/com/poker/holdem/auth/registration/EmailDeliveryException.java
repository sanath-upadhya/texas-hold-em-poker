package com.poker.holdem.auth.registration;

/** The verification email could not be sent. Mapped to HTTP 503. */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(Throwable cause) {
        super("We couldn't send the verification email. Please try again.", cause);
    }
}
