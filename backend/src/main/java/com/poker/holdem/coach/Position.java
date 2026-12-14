package com.poker.holdem.coach;

import com.poker.holdem.history.Positions;
import java.util.List;

/** Where a player sat relative to the button, in the four groups the Coach talks about. */
public enum Position {
    EARLY, MIDDLE, LATE, BLINDS;

    /** The player's group from the button and the seats dealt in. Heads-up: the button is LATE. */
    public static Position of(int button, List<Integer> seats, int seat) {
        String name = Positions.of(button, seats).get(seat);
        if (name == null) {
            return MIDDLE;
        }
        return switch (name) {
            case "BTN", "CO" -> LATE;
            case "SB", "BB" -> BLINDS;
            case "UTG", "UTG+1", "UTG+2" -> EARLY;
            default -> MIDDLE;
        };
    }
}
