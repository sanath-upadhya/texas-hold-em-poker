package io.github.sanathupadhya.auth;

/** Wrong emailed code (400 with {@code attemptsRemaining}); at 0 the request is gone. */
public class InvalidCodeException extends RuntimeException {

    private final int attemptsRemaining;

    /** @param noAttemptsLeft the message once no attempts are left (what to do instead) */
    public InvalidCodeException(int attemptsRemaining, String noAttemptsLeft) {
        super(attemptsRemaining > 0 ? "Incorrect code." : noAttemptsLeft);
        this.attemptsRemaining = attemptsRemaining;
    }

    public int getAttemptsRemaining() {
        return attemptsRemaining;
    }
}
