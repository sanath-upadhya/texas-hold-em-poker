package com.poker.holdem.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** An immutable playing card. */
public record Card(Rank rank, Suit suit) {

    public Card {
        Objects.requireNonNull(rank, "rank");
        Objects.requireNonNull(suit, "suit");
    }

    /** Two-character ASCII code used for storage, e.g. {@code "As"} or {@code "Td"}. */
    public String code() {
        return rank.label() + suit.code();
    }

    /** Parses a code produced by {@link #code()}. */
    public static Card fromCode(String code) {
        if (code == null || code.length() != 2) {
            throw new IllegalArgumentException("Card code must be 2 characters: " + code);
        }
        return new Card(Rank.fromLabel(code.charAt(0)), Suit.fromCode(code.charAt(1)));
    }

    /** Joins cards into one string of codes, e.g. {@code "AsKd7h"}. */
    public static String toCodes(List<Card> cards) {
        StringBuilder sb = new StringBuilder(cards.size() * 2);
        cards.forEach(c -> sb.append(c.code()));
        return sb.toString();
    }

    /** Parses a string produced by {@link #toCodes(List)}. */
    public static List<Card> fromCodes(String codes) {
        if (codes.length() % 2 != 0) {
            throw new IllegalArgumentException("Card codes must have even length: " + codes);
        }
        List<Card> cards = new ArrayList<>(codes.length() / 2);
        for (int i = 0; i < codes.length(); i += 2) {
            cards.add(fromCode(codes.substring(i, i + 2)));
        }
        return List.copyOf(cards);
    }

    /** Short form such as {@code "A♠"} or {@code "T♥"}. */
    @Override
    public String toString() {
        return rank.label() + suit.symbol();
    }
}
