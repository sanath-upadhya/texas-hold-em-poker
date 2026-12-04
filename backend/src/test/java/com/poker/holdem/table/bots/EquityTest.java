package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.poker.holdem.model.Card;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class EquityTest {

    private static double equity(String hole, String board, double... ranges) {
        return Equity.estimate(Card.fromCodes(hole), board.isEmpty() ? List.of() : Card.fromCodes(board), ranges,
                20_000, new Random(1));
    }

    @Test
    void matchesKnownPreflopOdds() {
        // Well-known figures: aces win about 85% heads-up and 56% against four random hands.
        assertThat(equity("AsAh", "", 0)).isCloseTo(0.85, within(0.015));
        assertThat(equity("AsAh", "", 0, 0, 0, 0)).isCloseTo(0.56, within(0.02));
        assertThat(equity("7c2d", "", 0)).isCloseTo(0.35, within(0.02));
    }

    @Test
    void madeHandsAndDeadHands() {
        assertThat(equity("AsKs", "QsJsTs")).as("no opponents").isEqualTo(1.0);
        assertThat(equity("AsKs", "QsJsTs", 0)).isEqualTo(1.0);
        assertThat(equity("2c3d", "AsKdQh8s9c", 0)).isLessThan(0.3);
    }

    @Test
    void aTighterRangeLowersEquity() {
        assertThat(equity("JcTc", "", 0.7)).isLessThan(equity("JcTc", "", 0) - 0.05);
    }

    @Test
    void startingStrengthRanksHands() {
        double aces = Equity.startingStrength(Card.fromCode("As"), Card.fromCode("Ah"));
        double suitedConnectors = Equity.startingStrength(Card.fromCode("9s"), Card.fromCode("8s"));
        double trash = Equity.startingStrength(Card.fromCode("7c"), Card.fromCode("2d"));
        assertThat(aces).isGreaterThan(0.99);
        assertThat(suitedConnectors).isBetween(trash, aces);
        assertThat(trash).isLessThan(0.1);
    }
}
