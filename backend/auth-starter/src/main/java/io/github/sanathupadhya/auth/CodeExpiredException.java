package io.github.sanathupadhya.auth;

/** The emailed code is too old (410); a resend sends a fresh one. */
public class CodeExpiredException extends RuntimeException {

    public CodeExpiredException() {
        super("This code has expired. Request a new one.");
    }
}
