package com.poker.holdem.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Whether the user wants to see table chat. */
public record TableChatSettingRequest(
        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean showTableChat) {
}
