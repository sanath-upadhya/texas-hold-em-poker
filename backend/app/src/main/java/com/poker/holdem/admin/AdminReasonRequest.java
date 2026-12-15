package com.poker.holdem.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why an admin locks an account (kept in the activity log; the player isn't told). */
public record AdminReasonRequest(
        @NotBlank @Size(max = 200) @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
}
