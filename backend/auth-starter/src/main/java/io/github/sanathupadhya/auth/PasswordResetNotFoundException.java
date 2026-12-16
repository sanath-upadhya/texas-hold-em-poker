package io.github.sanathupadhya.auth;

/** No such password reset waiting (404). */
public class PasswordResetNotFoundException extends RuntimeException {

    public PasswordResetNotFoundException() {
        super("This reset request is no longer valid. Please start again.");
    }
}
