package com.poker.holdem.persistence.entity;

import com.poker.holdem.model.ActionType;

/**
 * What a row in the hand history's action list records: a player's move, a forced bet, or the
 * part of a bet nobody called going back to its owner.
 */
public enum HandActionType {
    ANTE,
    SMALL_BLIND,
    BIG_BLIND,
    FOLD,
    CHECK,
    CALL,
    BET,
    RAISE,
    ALL_IN,
    RETURNED;

    public static HandActionType of(ActionType type) {
        return switch (type) {
            case FOLD -> FOLD;
            case CHECK -> CHECK;
            case CALL -> CALL;
            case BET -> BET;
            case RAISE -> RAISE;
            case ALL_IN -> ALL_IN;
        };
    }
}
