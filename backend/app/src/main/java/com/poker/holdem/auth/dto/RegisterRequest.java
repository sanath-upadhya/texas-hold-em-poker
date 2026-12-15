package com.poker.holdem.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
        String password,

        // The sign-up form's "I'm 18 or older and agree to the Terms and Privacy policy" box.
        @NotNull(message = "Please confirm you're 18 or older and agree to the Terms and Privacy policy")
        @AssertTrue(message = "Please confirm you're 18 or older and agree to the Terms and Privacy policy")
        Boolean acceptTerms,

        // Optional: a player's personal invite code (typed, or from an /invite link).
        @Size(max = 64)
        String inviteCode,

        // Optional: the code of a private table's /join link the visitor came from.
        @Size(max = 64)
        String tableInviteCode) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", email=" + email + ", password=***, acceptTerms=" + acceptTerms + "]";
    }
}
