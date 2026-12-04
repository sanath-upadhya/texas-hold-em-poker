package com.poker.holdem.table.api;

import com.poker.holdem.model.ActionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** {@code amount} is the "raise to" total for BET and RAISE; leave it 0 otherwise. */
public record ActionRequest(@NotNull ActionType type, @PositiveOrZero long amount) {}
