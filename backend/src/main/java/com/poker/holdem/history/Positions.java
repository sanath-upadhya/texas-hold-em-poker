package com.poker.holdem.history;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Table position names (BTN, SB, BB, UTG … CO) for the seats dealt into a hand. */
public final class Positions {

    /** The positions between the big blind and the button, by how many there are. */
    private static final List<List<String>> MIDDLE = List.of(
            List.of(),
            List.of("UTG"),
            List.of("UTG", "CO"),
            List.of("UTG", "HJ", "CO"),
            List.of("UTG", "MP", "HJ", "CO"),
            List.of("UTG", "UTG+1", "MP", "HJ", "CO"),
            List.of("UTG", "UTG+1", "UTG+2", "MP", "HJ", "CO"),
            List.of("UTG", "UTG+1", "UTG+2", "MP", "MP+1", "HJ", "CO"));

    private Positions() {
    }

    /**
     * @param button the dealer seat
     * @param seats  the seats dealt in, any order
     * @return seat to position. Heads-up the button is also the small blind and is called BTN.
     */
    public static Map<Integer, String> of(int button, List<Integer> seats) {
        // Clockwise from the seat after the button, so the button comes last.
        List<Integer> order = seats.stream()
                .sorted((a, b) -> Integer.compare(distance(button, a), distance(button, b)))
                .toList();
        Map<Integer, String> names = new HashMap<>();
        int n = order.size();
        if (n == 0) {
            return names;
        }
        names.put(order.get(n - 1), "BTN");
        if (n == 2) {
            names.put(order.get(0), "BB");
            return names;
        }
        names.put(order.get(0), "SB");
        names.put(order.get(1), "BB");
        List<String> middle = MIDDLE.get(Math.min(n - 3, MIDDLE.size() - 1));
        for (int i = 0; i < n - 3; i++) {
            names.put(order.get(2 + i), i < middle.size() ? middle.get(i) : "MP");
        }
        return names;
    }

    /** Seats clockwise from just after the button (1) round to the button itself (10). */
    private static int distance(int button, int seat) {
        int d = Math.floorMod(seat - button, 10);
        return d == 0 ? 10 : d;
    }
}
