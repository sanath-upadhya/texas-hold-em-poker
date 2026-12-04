package com.poker.holdem.history;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PositionsTest {

    @Test
    void headsUpTheButtonIsCalledButton() {
        assertEquals(Map.of(3, "BTN", 5, "BB"), Positions.of(3, List.of(5, 3)));
    }

    @Test
    void fiveHandedCountsClockwiseFromTheButtonAndWrapsAround() {
        assertEquals(Map.of(8, "BTN", 9, "SB", 0, "BB", 2, "UTG", 5, "CO"),
                Positions.of(8, List.of(0, 2, 5, 8, 9)));
    }

    @Test
    void tenHanded() {
        Map<Integer, String> names = Positions.of(0, List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9));
        assertEquals("SB", names.get(1));
        assertEquals("BB", names.get(2));
        assertEquals("UTG", names.get(3));
        assertEquals("HJ", names.get(8));
        assertEquals("CO", names.get(9));
        assertEquals("BTN", names.get(0));
    }
}
