package com.poker.holdem.model;

/** The four French-deck suits. Suits have no relative ranking in Texas Hold'em. */
public enum Suit {
    CLUBS('♣', 'c'),
    DIAMONDS('♦', 'd'),
    HEARTS('♥', 'h'),
    SPADES('♠', 's');

    private final char symbol;
    private final char code;

    Suit(char symbol, char code) {
        this.symbol = symbol;
        this.code = code;
    }

    /** Lower-case letter used in card codes such as {@code "As"}. */
    public char code() {
        return code;
    }

    public static Suit fromCode(char code) {
        for (Suit suit : values()) {
            if (suit.code == code) {
                return suit;
            }
        }
        throw new IllegalArgumentException("Unknown suit code: " + code);
    }

    public char symbol() {
        return symbol;
    }
}
