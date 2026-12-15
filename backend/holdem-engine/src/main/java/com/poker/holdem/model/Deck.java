package com.poker.holdem.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** A standard 52-card deck. Cards are dealt from the top. */
public class Deck {

    public static final int SIZE = 52;

    private final Deque<Card> cards = new ArrayDeque<>(SIZE);

    /** Creates a full, unshuffled deck. */
    public Deck() {
        for (Suit suit : Suit.values()) {
            for (Rank rank : Rank.values()) {
                cards.addLast(new Card(rank, suit));
            }
        }
    }

    /**
     * Shuffles the remaining cards. The random source is injected so tests can use a fixed seed;
     * production code should pass a {@link java.security.SecureRandom}.
     */
    public void shuffle(Random random) {
        Objects.requireNonNull(random, "random");
        List<Card> list = new ArrayList<>(cards);
        Collections.shuffle(list, random);
        cards.clear();
        cards.addAll(list);
    }

    /** Removes and returns the top card. */
    public Card deal() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Deck is empty");
        }
        return cards.pollFirst();
    }

    /** Discards the top card face down, as done before the flop, turn and river. */
    public void burn() {
        deal();
    }

    public int remaining() {
        return cards.size();
    }
}
