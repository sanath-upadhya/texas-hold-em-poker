package com.poker.holdem.engine;

import com.poker.holdem.model.Table;

/** Fixed settings of a table. Chips are play chips, so there is no rake. */
public record TableConfig(long smallBlind, long bigBlind, long ante, int maxSeats) {

    public TableConfig {
        if (smallBlind <= 0) {
            throw new IllegalArgumentException("smallBlind must be positive");
        }
        if (bigBlind < smallBlind) {
            throw new IllegalArgumentException("bigBlind must be at least smallBlind");
        }
        if (ante < 0) {
            throw new IllegalArgumentException("ante must not be negative");
        }
        if (maxSeats < Table.MIN_SEATS || maxSeats > Table.MAX_SEATS) {
            throw new IllegalArgumentException(
                    "maxSeats must be between " + Table.MIN_SEATS + " and " + Table.MAX_SEATS);
        }
    }
}
