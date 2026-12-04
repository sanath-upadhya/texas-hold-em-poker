package com.poker.holdem.history;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.model.Card;
import org.junit.jupiter.api.Test;

class HandNamesTest {

    private static String name(String codes) {
        return HandNames.describe(HandEvaluator.evaluate(Card.fromCodes(codes)));
    }

    @Test
    void namesEveryCategory() {
        assertEquals("High card, Ace", name("As9d7h4c2s"));
        assertEquals("Pair of Kings", name("KsKh7d2c9s3h4d"));
        assertEquals("Pair of Sixes", name("6s6h7d2c9s"));
        assertEquals("Two pair, Kings and Sevens", name("KsKh7d7c2s"));
        assertEquals("Three of a kind, Aces", name("AsAhAd7c2s"));
        assertEquals("Straight, Nine high", name("9s8h7d6c5s"));
        assertEquals("Straight, Five high", name("As2h3d4c5s"));
        assertEquals("Flush, Ace high", name("As9s7s4s2s"));
        assertEquals("Full house, Kings full of Sevens", name("KsKhKd7c7s"));
        assertEquals("Four of a kind, Queens", name("QsQhQdQc2s"));
        assertEquals("Straight flush, Nine high", name("9s8s7s6s5s"));
        assertEquals("Royal flush", name("AsKsQsJsTs"));
    }
}
