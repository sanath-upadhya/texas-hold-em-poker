package com.poker.holdem.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The current password (to prove it's really the account owner) and the new one. */
public record ChangePasswordRequest(
        @NotBlank
        String currentPassword,

        // Same rules as sign-up; UserService also checks the byte length (BCrypt uses 72 bytes).
        @NotBlank
        @Size(min = 8, max = 72)
        String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
    }
}
