package com.poker.holdem.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class CardTest {

    @Test
    void cardsWithSameRankAndSuitAreEqual() {
        assertEquals(new Card(Rank.ACE, Suit.SPADES), new Card(Rank.ACE, Suit.SPADES));
        assertNotEquals(new Card(Rank.ACE, Suit.SPADES), new Card(Rank.ACE, Suit.HEARTS));
    }

    @Test
    void toStringUsesShortForm() {
        assertEquals("A♠", new Card(Rank.ACE, Suit.SPADES).toString());
        assertEquals("T♥", new Card(Rank.TEN, Suit.HEARTS).toString());
        assertEquals("2♣", new Card(Rank.TWO, Suit.CLUBS).toString());
    }

    @Test
    void rejectsNulls() {
        assertThrows(NullPointerException.class, () -> new Card(null, Suit.CLUBS));
        assertThrows(NullPointerException.class, () -> new Card(Rank.TWO, null));
    }

    @Test
    void rankValuesAscend() {
        assertEquals(2, Rank.TWO.value());
        assertEquals(14, Rank.ACE.value());
    }

    @Test
    void codesRoundTrip() {
        assertEquals("As", new Card(Rank.ACE, Suit.SPADES).code());
        assertEquals(new Card(Rank.TEN, Suit.DIAMONDS), Card.fromCode("Td"));
        for (Rank r : Rank.values()) {
            for (Suit s : Suit.values()) {
                Card c = new Card(r, s);
                assertEquals(c, Card.fromCode(c.code()));
            }
        }
    }

    @Test
    void multipleCodesRoundTrip() {
        List<Card> board = Card.fromCodes("AsKd7h");
        assertEquals(3, board.size());
        assertEquals("AsKd7h", Card.toCodes(board));
        assertEquals(List.of(), Card.fromCodes(""));
    }

    @Test
    void rejectsBadCodes() {
        assertThrows(IllegalArgumentException.class, () -> Card.fromCode("1s"));
        assertThrows(IllegalArgumentException.class, () -> Card.fromCode("Ax"));
        assertThrows(IllegalArgumentException.class, () -> Card.fromCode("A"));
        assertThrows(IllegalArgumentException.class, () -> Card.fromCodes("AsK"));
    }
}
