package com.poker.holdem.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TableTest {

    @Test
    void seatCountMustBeTwoToTen() {
        assertThrows(IllegalArgumentException.class, () -> new Table(1));
        assertThrows(IllegalArgumentException.class, () -> new Table(11));
    }

    @Test
    void seatsPlayersUntilFull() {
        Table table = new Table(2);
        assertEquals(0, table.seatPlayer(new Player("a", "A", 100)));
        assertEquals(1, table.seatPlayer(new Player("b", "B", 100)));
        assertThrows(IllegalStateException.class, () -> table.seatPlayer(new Player("c", "C", 100)));
    }

    @Test
    void cannotSeatSamePlayerTwiceOrTakeOccupiedSeat() {
        Table table = new Table(6);
        Player a = new Player("a", "A", 100);
        table.seatPlayer(a, 3);
        assertThrows(IllegalStateException.class, () -> table.seatPlayer(a, 4));
        assertThrows(IllegalStateException.class, () -> table.seatPlayer(new Player("b", "B", 100), 3));
    }

    @Test
    void removePlayer() {
        Table table = new Table(6);
        table.seatPlayer(new Player("a", "A", 100));
        assertTrue(table.removePlayer("a"));
        assertFalse(table.removePlayer("a"));
        assertEquals(0, table.occupiedCount());
    }

    @Test
    void buttonSkipsEmptySeatsAndWraps() {
        Table table = new Table(6);
        table.seatPlayer(new Player("a", "A", 100), 1);
        table.seatPlayer(new Player("b", "B", 100), 4);

        table.moveButton();
        assertEquals(1, table.getDealerButtonIndex());
        table.moveButton();
        assertEquals(4, table.getDealerButtonIndex());
        table.moveButton();
        assertEquals(1, table.getDealerButtonIndex());
    }

    @Test
    void buttonNeedsPlayers() {
        assertThrows(IllegalStateException.class, () -> new Table(6).moveButton());
    }
}
