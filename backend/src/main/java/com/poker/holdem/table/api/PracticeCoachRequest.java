package com.poker.holdem.table.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Turns the practice coach on or off. */
public record PracticeCoachRequest(@NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean on) {}
