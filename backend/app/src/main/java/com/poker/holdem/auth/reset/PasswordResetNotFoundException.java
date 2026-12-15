package com.poker.holdem.auth.reset;

/**
 * No password reset with that id: it never existed, was already used, or was discarded after too
 * many wrong codes. Mapped to HTTP 404.
 */
public class PasswordResetNotFoundException extends RuntimeException {

    public PasswordResetNotFoundException() {
        super("This reset request is no longer valid. Please start again.");
    }
}
