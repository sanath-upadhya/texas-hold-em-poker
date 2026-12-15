package com.poker.holdem.auth;

/**
 * Login failed. Deliberately doesn't say whether the user or the password was wrong. Mapped to
 * HTTP 401.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid username or password");
    }
}
