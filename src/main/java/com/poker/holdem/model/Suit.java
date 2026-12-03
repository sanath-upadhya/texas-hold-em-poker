package com.poker.holdem.model;

/** The four French-deck suits. Suits have no relative ranking in Texas Hold'em. */
public enum Suit {
    CLUBS('♣'),
    DIAMONDS('♦'),
    HEARTS('♥'),
    SPADES('♠');

    private final char symbol;

    Suit(char symbol) {
        this.symbol = symbol;
    }

    public char symbol() {
        return symbol;
    }
}
