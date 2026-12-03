package com.poker.holdem.auth.registration;

/**
 * No pending registration with that id: it never existed, was already completed, or was
 * discarded after too many wrong codes. Mapped to HTTP 404.
 */
public class RegistrationNotFoundException extends RuntimeException {

    public RegistrationNotFoundException() {
        super("This registration is no longer valid. Please register again.");
    }
}
