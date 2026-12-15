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

    private static double againstBettor(String hole, String board, double boardRange) {
        return Equity.estimate(Card.fromCodes(hole), Card.fromCodes(board), new double[] {0},
                new double[] {boardRange}, 20_000, new Random(1));
    }

    @Test
    void aBettorWithSomethingOnTheBoardLowersEquity() {
        // Bottom pair on the river beats most random hands, but few hands that bet.
        double anyTwo = againstBettor("5c4d", "Ks9h5s2cJd", 0);
        double bettor = againstBettor("5c4d", "Ks9h5s2cJd", 0.55);
        assertThat(anyTwo).isGreaterThan(0.5);
        assertThat(bettor).isLessThan(0.25);
        // The nuts stays the nuts.
        assertThat(againstBettor("AhKh", "QhJhTh2c3d", 0.55)).isEqualTo(1.0);
    }

    @Test
    void boardRangesAreIgnoredBeforeTheFlop() {
        double plain = equity("JcTc", "", 0);
        double withBoardRange = Equity.estimate(Card.fromCodes("JcTc"), List.of(), new double[] {0},
                new double[] {0.5}, 20_000, new Random(1));
        assertThat(withBoardRange).isEqualTo(plain);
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
