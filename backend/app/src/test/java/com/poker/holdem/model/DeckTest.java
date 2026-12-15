package com.poker.holdem.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DeckTest {

    @Test
    void newDeckHas52UniqueCards() {
        Deck deck = new Deck();
        Set<Card> seen = new HashSet<>();
        while (deck.remaining() > 0) {
            seen.add(deck.deal());
        }
        assertEquals(52, seen.size());
    }

    @Test
    void dealAndBurnReduceRemaining() {
        Deck deck = new Deck();
        deck.deal();
        deck.burn();
        assertEquals(50, deck.remaining());
    }

    @Test
    void dealingFromEmptyDeckThrows() {
        Deck deck = new Deck();
        for (int i = 0; i < Deck.SIZE; i++) {
            deck.deal();
        }
        assertThrows(IllegalStateException.class, deck::deal);
    }

    @Test
    void sameSeedGivesSameOrder() {
        assertEquals(dealAll(seeded(42)), dealAll(seeded(42)));
    }

    @Test
    void shuffleChangesOrder() {
        assertNotEquals(dealAll(new Deck()), dealAll(seeded(42)));
    }

    private static Deck seeded(long seed) {
        Deck deck = new Deck();
        deck.shuffle(new Random(seed));
        return deck;
    }

    private static List<Card> dealAll(Deck deck) {
        List<Card> cards = new ArrayList<>();
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        return cards;
    }
}
