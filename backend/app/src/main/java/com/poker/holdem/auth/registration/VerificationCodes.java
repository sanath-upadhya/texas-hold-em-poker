package com.poker.holdem.auth.registration;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/** Generates 6-digit verification codes from a cryptographically secure random source. */
@Component
public class VerificationCodes {

    public static final int LENGTH = 6;

    private final SecureRandom random = new SecureRandom();

    public String next() {
        return String.format("%06d", random.nextInt(1_000_000));
    }
}
