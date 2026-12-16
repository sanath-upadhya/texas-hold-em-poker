package io.github.sanathupadhya.auth.codes;

import java.security.SecureRandom;

/** 6-digit codes from a cryptographically secure random source. */
public class VerificationCodes {

    public static final int LENGTH = 6;

    private final SecureRandom random = new SecureRandom();

    public String next() {
        return String.format("%06d", random.nextInt(1_000_000));
    }
}
