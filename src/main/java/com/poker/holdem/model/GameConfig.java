package com.poker.holdem.model;

/** Settings for a game, fixed when the game starts. */
public record GameConfig(long smallBlind, long bigBlind, long ante, long startingChips, int maxPlayers) {

    public GameConfig {
        if (smallBlind <= 0) {
            throw new IllegalArgumentException("smallBlind must be positive");
        }
        if (bigBlind < smallBlind) {
            throw new IllegalArgumentException("bigBlind must be at least smallBlind");
        }
        if (ante < 0) {
            throw new IllegalArgumentException("ante must not be negative");
        }
        if (startingChips < bigBlind) {
            throw new IllegalArgumentException("startingChips must be at least bigBlind");
        }
        if (maxPlayers < Table.MIN_SEATS || maxPlayers > Table.MAX_SEATS) {
            throw new IllegalArgumentException(
                    "maxPlayers must be between " + Table.MIN_SEATS + " and " + Table.MAX_SEATS);
        }
    }
}
