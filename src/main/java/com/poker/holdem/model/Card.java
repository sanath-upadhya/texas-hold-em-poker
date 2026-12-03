package com.poker.holdem.model;

import java.util.Objects;

/** An immutable playing card. */
public record Card(Rank rank, Suit suit) {

    public Card {
        Objects.requireNonNull(rank, "rank");
        Objects.requireNonNull(suit, "suit");
    }

    /** Short form such as {@code "A♠"} or {@code "T♥"}. */
    @Override
    public String toString() {
        return rank.label() + suit.symbol();
    }
}
