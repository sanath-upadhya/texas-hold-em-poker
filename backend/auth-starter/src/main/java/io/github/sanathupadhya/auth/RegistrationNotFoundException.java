package io.github.sanathupadhya.auth;

/** No such sign-up waiting (404): it was finished, thrown away after wrong codes, or expired long ago. */
public class RegistrationNotFoundException extends RuntimeException {

    public RegistrationNotFoundException() {
        super("This registration is no longer valid. Please register again.");
    }
}
