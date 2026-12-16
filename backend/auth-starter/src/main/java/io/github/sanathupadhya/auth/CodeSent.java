package io.github.sanathupadhya.auth;

import java.util.UUID;

/**
 * A code was emailed (or, for a password reset of an unknown address, would have been). Times are
 * relative (seconds from now) so a browser's countdown doesn't depend on its clock.
 *
 * @param id the sign-up or reset to verify
 * @param email the address, partly hidden ({@code a•••@example.com})
 * @param expiresInSeconds until the code stops working
 * @param resendInSeconds until another code can be sent
 */
public record CodeSent(UUID id, String email, long expiresInSeconds, long resendInSeconds) {

    /** {@code alice@example.com} becomes {@code a•••@example.com}. */
    public static String maskEmail(String email) {
        int at = email.indexOf('@');
        return at <= 0 ? "•••" : email.charAt(0) + "•••" + email.substring(at);
    }
}
