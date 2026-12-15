package com.poker.holdem.model;

import static com.poker.holdem.model.Rank.*;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluatedHandTest {

    // The comparison only looks at rank and tiebreakers, so the actual cards don't matter here.
    private static final List<Card> ANY_FIVE = List.of(
            new Card(TWO, Suit.CLUBS), new Card(THREE, Suit.CLUBS), new Card(FOUR, Suit.HEARTS),
            new Card(FIVE, Suit.SPADES), new Card(SEVEN, Suit.DIAMONDS));

    private static EvaluatedHand hand(HandRank rank, Rank... tiebreakers) {
        return new EvaluatedHand(rank, ANY_FIVE, List.of(tiebreakers));
    }

    @Test
    void higherCategoryWins() {
        assertTrue(hand(HandRank.FLUSH, TWO).beats(hand(HandRank.STRAIGHT, ACE)));
    }

    @Test
    void sameCategoryComparesTiebreakersInOrder() {
        EvaluatedHand kingsAndFives = hand(HandRank.TWO_PAIR, KING, FIVE, NINE);
        EvaluatedHand kingsAndFours = hand(HandRank.TWO_PAIR, KING, FOUR, ACE);
        assertTrue(kingsAndFives.beats(kingsAndFours));
    }

    @Test
    void kickerDecides() {
        assertTrue(hand(HandRank.ONE_PAIR, ACE, KING, NINE, THREE)
                .beats(hand(HandRank.ONE_PAIR, ACE, KING, EIGHT, SEVEN)));
    }

    @Test
    void identicalTiebreakersTie() {
        EvaluatedHand a = hand(HandRank.STRAIGHT, TEN);
        EvaluatedHand b = hand(HandRank.STRAIGHT, TEN);
        assertTrue(a.ties(b));
        assertFalse(a.beats(b));
    }

    @Test
    void requiresExactlyFiveCards() {
        assertThrows(IllegalArgumentException.class,
                () -> new EvaluatedHand(HandRank.HIGH_CARD, ANY_FIVE.subList(0, 4), List.of(SEVEN)));
    }
}
