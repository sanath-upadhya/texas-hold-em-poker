package io.github.sanathupadhya.webbasics;

/** A unique value (a username, an email, ...) is already in use. Mapped to HTTP 409 with {@code field}. */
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
