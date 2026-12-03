package com.poker.holdem.auth.dto;

import java.util.UUID;

/**
 * Returned when a code has been emailed. Times are relative (seconds from now) so the browser's
 * countdown doesn't depend on its clock matching the server's.
 *
 * @param email               the address the code went to, partly hidden (a•••@example.com)
 * @param expiresInSeconds    until the code stops working
 * @param resendInSeconds     until "Resend code" is allowed
 */
public record PendingRegistrationResponse(
        UUID registrationId, String email, long expiresInSeconds, long resendInSeconds) {
}
