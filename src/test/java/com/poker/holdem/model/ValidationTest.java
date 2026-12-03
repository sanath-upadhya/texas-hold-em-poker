package com.poker.holdem.model;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Validation and small behaviours of the simpler value types. */
class ValidationTest {

    @Test
    void gameConfigValidation() {
        assertDoesNotThrow(() -> new GameConfig(5, 10, 0, 1000, 9));
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(10, 5, 0, 1000, 9));
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(5, 10, -1, 1000, 9));
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(5, 10, 0, 1000, 11));
    }

    @Test
    void playerActionAmountMustMatchType() {
        assertDoesNotThrow(() -> PlayerAction.fold("p1"));
        assertDoesNotThrow(() -> new PlayerAction("p1", ActionType.RAISE, 50));
        assertThrows(IllegalArgumentException.class, () -> new PlayerAction("p1", ActionType.CALL, 0));
        assertThrows(IllegalArgumentException.class, () -> new PlayerAction("p1", ActionType.CHECK, 10));
    }

    @Test
    void bettingRoundAdvancesAndStopsAtShowdown() {
        assertEquals(BettingRound.FLOP, BettingRound.PRE_FLOP.next());
        assertEquals(BettingRound.SHOWDOWN, BettingRound.SHOWDOWN.next());
    }

    @Test
    void handLimitsBoardToFiveCardsAndTotalsPots() {
        Hand hand = new Hand(1, new Deck(), List.of("a", "b"));
        for (int i = 0; i < Hand.MAX_COMMUNITY_CARDS; i++) {
            hand.addCommunityCard(hand.getDeck().deal());
        }
        assertThrows(IllegalStateException.class, () -> hand.addCommunityCard(hand.getDeck().deal()));

        hand.getMainPot().add(100);
        Pot side = new Pot(List.of("a"));
        side.add(40);
        hand.addSidePot(side);
        assertEquals(140, hand.getTotalPot());
    }
}
