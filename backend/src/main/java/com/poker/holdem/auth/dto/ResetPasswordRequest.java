package com.poker.holdem.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** The emailed code and the new password (same rules as sign-up). */
public record ResetPasswordRequest(
        @NotNull UUID resetId,
        @NotNull @Pattern(regexp = "^\\d{6}$", message = "must be 6 digits") String code,
        @NotBlank @Size(min = 8, max = 72) String newPassword) {

    @Override
    public String toString() {
        return "ResetPasswordRequest[resetId=" + resetId + ", code=***, newPassword=***]";
    }
}
