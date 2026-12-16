package io.github.sanathupadhya.auth;

/** The code email couldn't be handed to the mail server (503); nothing was stored. */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(Throwable cause) {
        super("We couldn't send the verification email. Please try again.", cause);
    }
}
