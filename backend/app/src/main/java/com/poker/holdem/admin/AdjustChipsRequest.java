package com.poker.holdem.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Chips to add (positive) or remove (negative) from a player's balance, and why.
 */
public record AdjustChipsRequest(
        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Long amount,
        @NotBlank @Size(max = 200) @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
}
