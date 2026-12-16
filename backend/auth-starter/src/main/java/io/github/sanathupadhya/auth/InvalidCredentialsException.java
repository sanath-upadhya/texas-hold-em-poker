package io.github.sanathupadhya.auth;

/** Login failed. Deliberately doesn't say whether the user or the password was wrong (401). */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid username or password");
    }
}
