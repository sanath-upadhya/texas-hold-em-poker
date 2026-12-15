package com.poker.holdem.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Splits what each player put in this hand into a main pot and side pots. */
public final class Pots {

    /** A pot and the seats that can win it, in seat order. */
    public record Pot(long amount, List<Integer> eligibleSeats) {}

    private Pots() {}

    /**
     * Builds the pots. Each distinct amount committed by a player still in the hand closes a
     * level: everyone's chips up to that level go into one pot that only players who reached it
     * can win. Folded players' chips count but they are never eligible. Pots with the same
     * eligible players are merged.
     *
     * @param committed seat to total chips put in this hand (antes, blinds, bets)
     * @param live seats that have not folded
     */
    public static List<Pot> build(Map<Integer, Long> committed, Set<Integer> live) {
        TreeSet<Long> levels = new TreeSet<>();
        for (int seat : live) {
            long c = committed.getOrDefault(seat, 0L);
            if (c > 0) {
                levels.add(c);
            }
        }
        List<Pot> pots = new ArrayList<>();
        long previous = 0;
        for (long level : levels) {
            long amount = 0;
            for (long c : committed.values()) {
                amount += Math.max(0, Math.min(c, level) - previous);
            }
            List<Integer> eligible = new ArrayList<>();
            for (int seat : new TreeSet<>(live)) {
                if (committed.getOrDefault(seat, 0L) >= level) {
                    eligible.add(seat);
                }
            }
            if (!pots.isEmpty() && pots.getLast().eligibleSeats().equals(eligible)) {
                Pot last = pots.removeLast();
                pots.add(new Pot(last.amount() + amount, eligible));
            } else {
                pots.add(new Pot(amount, eligible));
            }
            previous = level;
        }
        // Chips a folded player put in above every live player's total (possible only before an
        // uncalled bet is returned) still belong to the last pot.
        long leftover = 0;
        for (long c : committed.values()) {
            leftover += Math.max(0, c - previous);
        }
        if (leftover > 0 && !pots.isEmpty()) {
            Pot last = pots.removeLast();
            pots.add(new Pot(last.amount() + leftover, last.eligibleSeats()));
        }
        return pots;
    }
}
