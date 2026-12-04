package com.poker.holdem.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The address of the account whose password was forgotten. */
public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 255) String email) {

    @Override
    public String toString() {
        return "ForgotPasswordRequest[email=***]";
    }
}
