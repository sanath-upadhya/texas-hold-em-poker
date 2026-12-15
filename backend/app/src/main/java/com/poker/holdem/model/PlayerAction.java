package com.poker.holdem.model;

import java.util.Objects;

/**
 * A single action taken by a player. {@code amount} is the number of chips added by this action
 * (0 for fold and check).
 */
public record PlayerAction(String playerId, ActionType type, long amount) {

    public PlayerAction {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(type, "type");
        if (type.involvesChips() && amount <= 0) {
            throw new IllegalArgumentException(type + " requires a positive amount");
        }
        if (!type.involvesChips() && amount != 0) {
            throw new IllegalArgumentException(type + " must have amount 0");
        }
    }

    public static PlayerAction fold(String playerId) {
        return new PlayerAction(playerId, ActionType.FOLD, 0);
    }

    public static PlayerAction check(String playerId) {
        return new PlayerAction(playerId, ActionType.CHECK, 0);
    }
}
