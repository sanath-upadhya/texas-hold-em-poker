package com.poker.holdem.model;

/** Card ranks in ascending order. Ace is high (14); ace-low straights are handled by the evaluator. */
public enum Rank {
    TWO(2, "2"),
    THREE(3, "3"),
    FOUR(4, "4"),
    FIVE(5, "5"),
    SIX(6, "6"),
    SEVEN(7, "7"),
    EIGHT(8, "8"),
    NINE(9, "9"),
    TEN(10, "T"),
    JACK(11, "J"),
    QUEEN(12, "Q"),
    KING(13, "K"),
    ACE(14, "A");

    private final int value;
    private final String label;

    Rank(int value, String label) {
        this.value = value;
        this.label = label;
    }

    public int value() {
        return value;
    }

    public String label() {
        return label;
    }

    public static Rank fromLabel(char label) {
        for (Rank rank : values()) {
            if (rank.label.charAt(0) == label) {
                return rank;
            }
        }
        throw new IllegalArgumentException("Unknown rank label: " + label);
    }
}
