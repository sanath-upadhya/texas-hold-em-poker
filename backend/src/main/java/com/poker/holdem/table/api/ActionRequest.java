package com.poker.holdem.table.api;

import com.poker.holdem.model.ActionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * {@code amount} is the "raise to" total for BET and RAISE; the other actions don't need it.
 */
public record ActionRequest(@NotNull ActionType type, @PositiveOrZero Long amount) {

    /** The amount, 0 when it was left out. */
    public long amountOrZero() {
        return amount == null ? 0 : amount;
    }
}
