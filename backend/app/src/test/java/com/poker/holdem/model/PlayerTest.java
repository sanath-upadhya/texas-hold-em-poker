package com.poker.holdem.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlayerTest {

    private final Player player = new Player("p1", "Alice", 1000);

    @Test
    void betMovesChipsFromStack() {
        player.bet(100);
        assertEquals(900, player.getChips());
        assertEquals(100, player.getCurrentBet());
        assertEquals(PlayerStatus.ACTIVE, player.getStatus());
    }

    @Test
    void bettingWholeStackGoesAllIn() {
        player.bet(1000);
        assertEquals(0, player.getChips());
        assertEquals(PlayerStatus.ALL_IN, player.getStatus());
        assertTrue(player.isInHand());
    }

    @Test
    void cannotBetMoreThanStackOrNonPositive() {
        assertThrows(IllegalArgumentException.class, () -> player.bet(1001));
        assertThrows(IllegalArgumentException.class, () -> player.bet(0));
        assertThrows(IllegalArgumentException.class, () -> player.bet(-5));
    }

    @Test
    void foldedPlayerCannotBet() {
        player.fold();
        assertFalse(player.isInHand());
        assertThrows(IllegalStateException.class, () -> player.bet(10));
    }

    @Test
    void atMostTwoHoleCards() {
        player.receiveCard(new Card(Rank.ACE, Suit.SPADES));
        player.receiveCard(new Card(Rank.KING, Suit.SPADES));
        assertThrows(IllegalStateException.class,
                () -> player.receiveCard(new Card(Rank.QUEEN, Suit.SPADES)));
    }

    @Test
    void resetForNewHandClearsStateAndDetectsBust() {
        player.receiveCard(new Card(Rank.ACE, Suit.SPADES));
        player.bet(1000);
        player.resetForNewHand();
        assertTrue(player.getHoleCards().isEmpty());
        assertEquals(0, player.getCurrentBet());
        assertEquals(PlayerStatus.BUSTED, player.getStatus());
    }

    @Test
    void sittingOutSurvivesNewHand() {
        player.sitOut();
        player.resetForNewHand();
        assertEquals(PlayerStatus.SITTING_OUT, player.getStatus());
        player.sitIn();
        assertEquals(PlayerStatus.ACTIVE, player.getStatus());
    }

    @Test
    void rejectsInvalidConstruction() {
        assertThrows(IllegalArgumentException.class, () -> new Player(" ", "Bob", 10));
        assertThrows(IllegalArgumentException.class, () -> new Player("p2", "Bob", -1));
    }
}
