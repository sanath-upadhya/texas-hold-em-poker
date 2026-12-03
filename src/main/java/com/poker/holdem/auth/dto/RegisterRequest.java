package com.poker.holdem.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank
        @Size(min = 3, max = 32)
        @Pattern(regexp = "^[A-Za-z0-9_]*$", message = "may only contain letters, digits and underscores")
        String username,

        @NotBlank
        @Email
        @Size(max = 255)
        String email,

        // BCrypt only uses the first 72 bytes; AuthService also checks the byte length.
        @NotBlank
        @Size(min = 8, max = 72)
        String password) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", email=" + email + ", password=***]";
    }
}
