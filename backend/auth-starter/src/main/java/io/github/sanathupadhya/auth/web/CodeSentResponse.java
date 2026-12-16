package io.github.sanathupadhya.auth.web;

import io.github.sanathupadhya.auth.CodeSent;
import java.util.UUID;

/**
 * A code was emailed. {@code id} is the sign-up or reset to verify; times are seconds from now.
 *
 * @param email the address, partly hidden ({@code a•••@example.com})
 */
public record CodeSentResponse(UUID id, String email, long expiresInSeconds, long resendInSeconds) {

    static CodeSentResponse from(CodeSent sent) {
        return new CodeSentResponse(sent.id(), sent.email(), sent.expiresInSeconds(), sent.resendInSeconds());
    }
}
