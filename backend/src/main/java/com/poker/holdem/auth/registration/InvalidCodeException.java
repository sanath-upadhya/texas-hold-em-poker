package com.poker.holdem.auth.registration;

/** Wrong code. Mapped to HTTP 400 with the attempts left (0 = registration discarded). */
public class InvalidCodeException extends RuntimeException {

    private final int attemptsRemaining;

    public InvalidCodeException(int attemptsRemaining) {
        super(attemptsRemaining > 0
                ? "Incorrect code."
                : "Too many incorrect codes. Please register again.");
        this.attemptsRemaining = attemptsRemaining;
    }

    public int getAttemptsRemaining() {
        return attemptsRemaining;
    }
}
