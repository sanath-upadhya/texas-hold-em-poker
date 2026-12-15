package com.poker.holdem.table.bots;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How people play, as a few habits measured from real hands: how many hands they play
 * ({@code vpip}), raise before the flop ({@code pfr}), bet when nobody has
 * ({@code betWhenChecked}), fold or raise when someone has ({@code foldToBet},
 * {@code raiseWhenFacing}). {@link PersonPolicy} plays like this, so tuning can try bot settings
 * against "a typical person" without real people at the table.
 *
 * @param hands how many player-hands the numbers come from (0 = the {@link #TYPICAL} guess)
 */
public record PlayerProfile(int hands, double vpip, double pfr, double betWhenChecked, double foldToBet,
                            double raiseWhenFacing) {

    /** A guess at a typical casual player, used until there are enough real hands. */
    public static final PlayerProfile TYPICAL = new PlayerProfile(0, 0.32, 0.14, 0.3, 0.45, 0.08);

    /** Fewer player-hands than this and the guess is used. */
    public static final int MIN_HANDS = 200;

    /** An action in a hand, as the hand history stores it ({@code streetTotal} = "raise to", null for antes). */
    public record Action(String player, String street, String type, Long streetTotal) {}

    /** Counts habits over hands, then {@link #build}s the profile. Not thread-safe. */
    public static final class Builder {
        private int hands;
        private int vpip;
        private int pfr;
        private int unopposed;
        private int betUnopposed;
        private int facing;
        private int foldFacing;
        private int raiseFacing;

        /**
         * Adds one hand: its actions in order, and which players in it are people (bots' actions
         * still set the bets the people face).
         */
        public Builder addHand(List<Action> actions, java.util.Set<String> people) {
            Map<String, Long> streetTotals = new HashMap<>();
            String street = null;
            long highest = 0;
            Map<String, boolean[]> preflop = new HashMap<>(); // [played, raised]
            for (Action a : actions) {
                if (!a.street().equals(street)) {
                    street = a.street();
                    streetTotals.clear();
                    highest = 0;
                }
                String type = a.type();
                boolean forced = type.equals("SMALL_BLIND") || type.equals("BIG_BLIND") || type.equals("ANTE");
                boolean person = people.contains(a.player());
                if (person && !forced && !type.equals("RETURNED")) {
                    boolean raising = type.equals("BET") || type.equals("RAISE") || type.equals("ALL_IN");
                    long mine = streetTotals.getOrDefault(a.player(), 0L);
                    boolean facingBet = highest > mine;
                    if (street.equals("PRE_FLOP")) {
                        boolean[] p = preflop.computeIfAbsent(a.player(), k -> new boolean[2]);
                        if (type.equals("CALL") || raising) {
                            p[0] = true;
                        }
                        if (raising) {
                            p[1] = true;
                        }
                    } else if (facingBet) {
                        facing++;
                        if (type.equals("FOLD")) {
                            foldFacing++;
                        } else if (raising) {
                            raiseFacing++;
                        }
                    } else {
                        unopposed++;
                        if (raising) {
                            betUnopposed++;
                        }
                    }
                }
                if (a.streetTotal() != null && !type.equals("RETURNED")) {
                    streetTotals.put(a.player(), a.streetTotal());
                    highest = Math.max(highest, a.streetTotal());
                }
            }
            for (String p : people) {
                hands++;
                boolean[] played = preflop.get(p);
                if (played != null && played[0]) {
                    vpip++;
                }
                if (played != null && played[1]) {
                    pfr++;
                }
            }
            return this;
        }

        /** The measured profile, or {@link #TYPICAL} with too few hands. Each share is kept to a sane range. */
        public PlayerProfile build() {
            if (hands < MIN_HANDS) {
                return TYPICAL;
            }
            return new PlayerProfile(hands,
                    share(vpip, hands, TYPICAL.vpip, 0.1, 0.9),
                    share(pfr, hands, TYPICAL.pfr, 0.02, 0.6),
                    share(betUnopposed, unopposed, TYPICAL.betWhenChecked, 0.05, 0.8),
                    share(foldFacing, facing, TYPICAL.foldToBet, 0.1, 0.85),
                    share(raiseFacing, facing, TYPICAL.raiseWhenFacing, 0.0, 0.4));
        }

        private static double share(int count, int of, double fallback, double min, double max) {
            if (of < 30) {
                return fallback;
            }
            return Math.max(min, Math.min(max, (double) count / of));
        }
    }
}
