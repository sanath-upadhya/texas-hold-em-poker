package com.poker.holdem.model;

public enum ActionType {
    FOLD,
    CHECK,
    CALL,
    BET,
    RAISE,
    ALL_IN;

    /** True if this action puts chips into the pot. */
    public boolean involvesChips() {
        return this == CALL || this == BET || this == RAISE || this == ALL_IN;
    }
}
