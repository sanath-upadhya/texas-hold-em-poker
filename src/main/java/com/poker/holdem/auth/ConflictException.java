package com.poker.holdem.auth;

/** A unique value (username or email) is already in use. Mapped to HTTP 409. */
public class ConflictException extends RuntimeException {

    private final String field;

    public ConflictException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
