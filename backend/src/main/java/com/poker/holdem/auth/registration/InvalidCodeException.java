package com.poker.holdem.auth.registration;

/** Wrong code. Mapped to HTTP 400 with the attempts left (0 = registration or reset discarded). */
public class InvalidCodeException extends RuntimeException {

    private final int attemptsRemaining;

    public InvalidCodeException(int attemptsRemaining) {
        this(attemptsRemaining, "Too many incorrect codes. Please register again.");
    }

    /** @param noAttemptsLeft the message once no attempts are left (what to do instead) */
    public InvalidCodeException(int attemptsRemaining, String noAttemptsLeft) {
        super(attemptsRemaining > 0 ? "Incorrect code." : noAttemptsLeft);
        this.attemptsRemaining = attemptsRemaining;
    }

    public int getAttemptsRemaining() {
        return attemptsRemaining;
    }
}
