package com.poker.holdem.model;

import java.util.Objects;

/** An occupied seat at the table. */
public record Seat(int index, Player player) {

    public Seat {
        if (index < 0) {
            throw new IllegalArgumentException("index must not be negative");
        }
        Objects.requireNonNull(player, "player");
    }
}
