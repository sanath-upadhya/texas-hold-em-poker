package com.poker.holdem.auth.registration;

/** The code has expired (whether or not it was right). Mapped to HTTP 410. */
public class CodeExpiredException extends RuntimeException {

    public CodeExpiredException() {
        super("This code has expired. Request a new one.");
    }
}
