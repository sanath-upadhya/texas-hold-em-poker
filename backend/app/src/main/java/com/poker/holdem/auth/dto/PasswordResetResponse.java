package com.poker.holdem.auth.dto;

import java.util.UUID;

/**
 * Returned when a reset code has been requested. The same whether or not the address has an
 * account. Times are relative (seconds from now), like {@link PendingRegistrationResponse}.
 *
 * @param email            the address, partly hidden (a•••@example.com)
 * @param expiresInSeconds until the code stops working
 * @param resendInSeconds  until "Resend code" is allowed
 */
public record PasswordResetResponse(UUID resetId, String email, long expiresInSeconds, long resendInSeconds) {
}
