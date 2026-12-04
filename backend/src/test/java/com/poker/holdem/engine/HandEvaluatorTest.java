package com.poker.holdem.engine;

import static com.poker.holdem.engine.HandEvaluator.evaluate;
import static com.poker.holdem.model.Rank.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.model.EvaluatedHand;
import com.poker.holdem.model.HandRank;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HandEvaluatorTest {

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
        "AsKs, QsJsTs2d3c, ROYAL_FLUSH",
        "9h8h, 7h6h5h2c2d, STRAIGHT_FLUSH",
        "Ad2d, 3d4d5dKcKh, STRAIGHT_FLUSH",
        "7c7d, 7h7sKdKcKh, FOUR_OF_A_KIND",
        "QcQd, Qh9s9d9c2h, FULL_HOUSE",
        "Ah2h, 9h5hKh7c7d, FLUSH",
        "Ac2d, 3h4s5cKdQh, STRAIGHT",
        "Tc9d, 8h7s6cAdAh, STRAIGHT",
        "5c5d, 5hKsQc8d2h, THREE_OF_A_KIND",
        "KcKd, 8h8sQc2d3h, TWO_PAIR",
        "Ac9d, 9hKs5c3d2h, ONE_PAIR",
        "Ac9d, Th3s5c7d2h, HIGH_CARD",
    })
    void recognisesEveryCategory(String hole, String board, HandRank expected) {
        assertEquals(expected, evaluate(hole, board).rank());
    }

    @Test
    void wheelIsFiveHighAndLosesToSixHigh() {
        EvaluatedHand wheel = evaluate("Ac2d", "3h4s5cKdQh");
        EvaluatedHand sixHigh = evaluate("6c2d", "3h4s5cKdQh");
        assertEquals(List.of(FIVE), wheel.tiebreakers());
        assertEquals("5c4s3h2dAc", Card.toCodes(wheel.bestFive()));
        assertTrue(sixHigh.beats(wheel));
    }

    @Test
    void steelWheelIsAStraightFlushNotRoyal() {
        EvaluatedHand hand = evaluate("Ad2d", "3d4d5dKdQd");
        assertEquals(HandRank.STRAIGHT_FLUSH, hand.rank());
        assertEquals(List.of(FIVE), hand.tiebreakers());
    }

    @Test
    void flushUsesTheTopFiveCardsOfTheSuit() {
        EvaluatedHand hand = evaluate("Ah2h", "9h5hKh7h7d");
        assertEquals(List.of(ACE, KING, NINE, SEVEN, FIVE), hand.tiebreakers());
        assertEquals("AhKh9h7h5h", Card.toCodes(hand.bestFive()));
    }

    @Test
    void straightFlushBeatsAHigherPlainStraight() {
        // Board has a 6-high straight flush in hearts and also an ace-high straight using other cards.
        EvaluatedHand hand = evaluate("2h3h", "4h5h6hTcJc");
        assertEquals(HandRank.STRAIGHT_FLUSH, hand.rank());
        assertEquals(List.of(SIX), hand.tiebreakers());
    }

    @Test
    void sixCardStraightUsesTheTopFive() {
        EvaluatedHand hand = evaluate("9c8d", "7h6s5cTd2h");
        assertEquals(List.of(TEN), hand.tiebreakers());
    }

    @Test
    void fullHouseWithTwoTripsTakesTheHigherTripsAndPairsTheLower() {
        EvaluatedHand hand = evaluate("9c9d", "9hKsKcKd2h");
        assertEquals(HandRank.FULL_HOUSE, hand.rank());
        assertEquals(List.of(KING, NINE), hand.tiebreakers());
    }

    @Test
    void fullHouseWithTwoPairsTakesTheHigherPair() {
        EvaluatedHand hand = evaluate("5c5d", "5hQsQc9d9h");
        assertEquals(List.of(FIVE, QUEEN), hand.tiebreakers());
    }

    @Test
    void quadsKickerCanBeAPairedCard() {
        EvaluatedHand hand = evaluate("7c7d", "7h7sKdKc2h");
        assertEquals(List.of(SEVEN, KING), hand.tiebreakers());
    }

    @Test
    void threePairsUseTheThirdPairAsKickerWhenHighest() {
        EvaluatedHand hand = evaluate("KcKd", "8h8s4c4dQh");
        assertEquals(HandRank.TWO_PAIR, hand.rank());
        assertEquals(List.of(KING, EIGHT, QUEEN), hand.tiebreakers());

        EvaluatedHand pairKicker = evaluate("KcKd", "8h8sQcQd2h");
        assertEquals(List.of(KING, QUEEN, EIGHT), pairKicker.tiebreakers());
    }

    @Test
    void kickersDecideBetweenEqualPairs() {
        EvaluatedHand aceKicker = evaluate("9cAd", "9hKs5c3d2h");
        EvaluatedHand queenKicker = evaluate("9dQc", "9hKs5c3d2h");
        assertEquals(List.of(NINE, ACE, KING, FIVE), aceKicker.tiebreakers());
        assertTrue(aceKicker.beats(queenKicker));
    }

    @Test
    void boardPlaysForBothPlayersIsATie() {
        EvaluatedHand a = evaluate("2c3d", "AhKsQcJdTh");
        EvaluatedHand b = evaluate("4c5d", "AhKsQcJdTh");
        assertTrue(a.ties(b));
    }

    @Test
    void suitsNeverBreakTies() {
        assertTrue(evaluate("AsKs", "Qs9s2s3d4c").ties(evaluate("AhKh", "Qh9h2h3d4c")));
    }

    @Test
    void rejectsTooFewTooManyOrDuplicateCards() {
        assertThrows(IllegalArgumentException.class, () -> evaluate("AsKs", "Qs9s"));
        assertThrows(IllegalArgumentException.class, () -> evaluate("AsKs", "Qs9s2s3d4c5c"));
        assertThrows(IllegalArgumentException.class, () -> evaluate("AsAs", "Qs9s2s"));
    }

    /** Every five-card hand once: the category counts are the well-known totals. */
    @Test
    void allFiveCardHandsHaveTheKnownCategoryCounts() {
        List<Card> deck = fullDeck();
        Map<HandRank, Integer> counts = new EnumMap<>(HandRank.class);
        int total = 0;
        for (int a = 0; a < 52; a++) {
            for (int b = a + 1; b < 52; b++) {
                for (int c = b + 1; c < 52; c++) {
                    for (int d = c + 1; d < 52; d++) {
                        for (int e = d + 1; e < 52; e++) {
                            HandRank rank = evaluate(List.of(deck.get(a), deck.get(b), deck.get(c),
                                    deck.get(d), deck.get(e))).rank();
                            counts.merge(rank, 1, Integer::sum);
                            total++;
                        }
                    }
                }
            }
        }
        assertEquals(2_598_960, total);
        assertEquals(4, counts.get(HandRank.ROYAL_FLUSH));
        assertEquals(36, counts.get(HandRank.STRAIGHT_FLUSH));
        assertEquals(624, counts.get(HandRank.FOUR_OF_A_KIND));
        assertEquals(3_744, counts.get(HandRank.FULL_HOUSE));
        assertEquals(5_108, counts.get(HandRank.FLUSH));
        assertEquals(10_200, counts.get(HandRank.STRAIGHT));
        assertEquals(54_912, counts.get(HandRank.THREE_OF_A_KIND));
        assertEquals(123_552, counts.get(HandRank.TWO_PAIR));
        assertEquals(1_098_240, counts.get(HandRank.ONE_PAIR));
        assertEquals(1_302_540, counts.get(HandRank.HIGH_CARD));
    }

    /**
     * Random seven-card hands: the direct evaluation must equal the slow, obviously-correct
     * answer of evaluating all 21 five-card subsets and keeping the best.
     */
    @Test
    void sevenCardResultMatchesBestOfAllFiveCardSubsets() {
        Random random = new Random(20261203);
        for (int i = 0; i < 50_000; i++) {
            Deck deck = new Deck();
            deck.shuffle(random);
            List<Card> seven = new ArrayList<>();
            for (int k = 0; k < 7; k++) {
                seven.add(deck.deal());
            }
            EvaluatedHand fast = evaluate(seven);
            EvaluatedHand slow = bestOfSubsets(seven);
            assertEquals(slow.rank(), fast.rank(), () -> "rank for " + Card.toCodes(seven));
            assertEquals(slow.tiebreakers(), fast.tiebreakers(), () -> "tiebreakers for " + Card.toCodes(seven));
            assertTrue(new HashSet<>(seven).containsAll(fast.bestFive()));
            assertEquals(fast.rank(), evaluate(fast.bestFive()).rank(), "bestFive must make the same hand");
            assertEquals(fast.tiebreakers(), evaluate(fast.bestFive()).tiebreakers());
        }
    }

    private static EvaluatedHand bestOfSubsets(List<Card> seven) {
        EvaluatedHand best = null;
        for (int skipA = 0; skipA < 7; skipA++) {
            for (int skipB = skipA + 1; skipB < 7; skipB++) {
                List<Card> five = new ArrayList<>(5);
                for (int k = 0; k < 7; k++) {
                    if (k != skipA && k != skipB) {
                        five.add(seven.get(k));
                    }
                }
                EvaluatedHand h = evaluate(five);
                if (best == null || h.beats(best)) {
                    best = h;
                }
            }
        }
        return best;
    }

    private static List<Card> fullDeck() {
        Deck deck = new Deck();
        List<Card> cards = new ArrayList<>(Deck.SIZE);
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        return cards;
    }
}
