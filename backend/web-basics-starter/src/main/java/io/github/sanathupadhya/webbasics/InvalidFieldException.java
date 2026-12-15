package io.github.sanathupadhya.webbasics;

/** A request field failed a check that annotations can't express. Mapped to HTTP 400. */
public class InvalidFieldException extends RuntimeException {

    private final String field;

    public InvalidFieldException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
