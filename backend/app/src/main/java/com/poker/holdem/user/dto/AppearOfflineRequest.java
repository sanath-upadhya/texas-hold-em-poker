package com.poker.holdem.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Whether friends should see the user as offline. */
public record AppearOfflineRequest(
        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean appearOffline) {
}
