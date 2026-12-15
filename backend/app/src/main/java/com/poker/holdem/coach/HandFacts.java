package com.poker.holdem.coach;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What one hand says about how the player played it: the yes/no facts the Coach's numbers count.
 * Each "could" is a chance to do something (the bottom of a rate), each "did" whether they did it.
 *
 * @param played          put chips in before the flop by choice (VPIP)
 * @param raisedPreflop   raised before the flop (PFR)
 * @param couldReraise    faced exactly one raise before the flop with a decision to make
 * @param reraised        re-raised it (3-bet)
 * @param betsAfterFlop   bets and raises after the flop
 * @param callsAfterFlop  calls after the flop
 * @param couldCbet       raised last before the flop, then first to bet on the flop with no bet yet
 * @param cbet            bet the flop then (continuation bet)
 * @param facedCbet       called before the flop, then faced the preflop raiser's flop bet
 * @param foldedToCbet    folded to it
 * @param sawFlop         was still in when the flop came
 * @param showdown        reached showdown
 * @param wonShowdown     reached showdown and won chips
 * @param foldedOn        the street the player folded on, or null
 */
public record HandFacts(CoachHand hand, Position position, boolean played, boolean raisedPreflop,
                        boolean couldReraise, boolean reraised, int betsAfterFlop, int callsAfterFlop,
                        boolean couldCbet, boolean cbet, boolean facedCbet, boolean foldedToCbet,
                        boolean sawFlop, boolean showdown, boolean wonShowdown, String foldedOn) {

    private static final String PRE_FLOP = "PRE_FLOP";
    private static final String FLOP = "FLOP";

    public static HandFacts of(CoachHand hand) {
        int me = hand.seat();
        Map<Integer, Long> streetBets = new HashMap<>();
        String street = null;
        long highest = 0;
        int preflopRaises = 0;
        Integer lastPreflopRaiser = null;
        boolean played = false;
        boolean raisedPreflop = false;
        boolean couldReraise = false;
        boolean reraised = false;
        int betsAfter = 0;
        int callsAfter = 0;
        boolean couldCbet = false;
        boolean cbet = false;
        boolean facedCbet = false;
        boolean foldedToCbet = false;
        boolean flopDealt = hand.board().size() >= 3;
        boolean myFirstFlopMove = true;
        Integer flopFirstBettor = null;
        int flopRaises = 0;
        String foldedOn = null;

        for (CoachHand.Act a : hand.actions()) {
            String type = a.type();
            if ("ANTE".equals(type) || a.street() == null) {
                continue;
            }
            if (!a.street().equals(street)) {
                street = a.street();
                streetBets.clear();
                highest = 0;
            }
            if (!PRE_FLOP.equals(street)) {
                flopDealt = true;
            }
            if ("RETURNED".equals(type)) {
                streetBets.merge(a.seat(), -a.amount(), Long::sum);
                continue;
            }
            long before = streetBets.getOrDefault(a.seat(), 0L);
            long after = before + a.amount();
            boolean facing = highest > before;
            boolean raising = switch (type) {
                case "BET", "RAISE" -> true;
                case "ALL_IN" -> after > highest;
                default -> false;
            };
            boolean calling = "CALL".equals(type) || ("ALL_IN".equals(type) && !raising);
            boolean forced = "SMALL_BLIND".equals(type) || "BIG_BLIND".equals(type);

            if (a.seat() == me && !forced) {
                if (PRE_FLOP.equals(street)) {
                    if (raising || calling) {
                        played = true;
                    }
                    if (raising) {
                        raisedPreflop = true;
                    }
                    if (!couldReraise && preflopRaises == 1 && lastPreflopRaiser != null && lastPreflopRaiser != me) {
                        couldReraise = true;
                        reraised = raising;
                    }
                } else {
                    if (raising) {
                        betsAfter++;
                    } else if (calling) {
                        callsAfter++;
                    }
                    if (FLOP.equals(street)) {
                        if (myFirstFlopMove && Integer.valueOf(me).equals(lastPreflopRaiser) && highest == 0) {
                            couldCbet = true;
                            cbet = raising;
                        }
                        myFirstFlopMove = false;
                        if (!facedCbet && lastPreflopRaiser != null && lastPreflopRaiser != me
                                && lastPreflopRaiser.equals(flopFirstBettor) && flopRaises == 1 && facing) {
                            facedCbet = true;
                            foldedToCbet = "FOLD".equals(type);
                        }
                    }
                }
                if ("FOLD".equals(type)) {
                    foldedOn = street;
                }
            }

            if (raising) {
                if (PRE_FLOP.equals(street)) {
                    preflopRaises++;
                    lastPreflopRaiser = a.seat();
                } else if (FLOP.equals(street)) {
                    if (flopFirstBettor == null) {
                        flopFirstBettor = a.seat();
                    }
                    flopRaises++;
                }
            }
            if ("BIG_BLIND".equals(type) || "SMALL_BLIND".equals(type) || raising || calling) {
                streetBets.put(a.seat(), after);
                highest = Math.max(highest, after);
            }
        }

        boolean showdown = "SHOWDOWN".equals(hand.outcome()) || "MUCKED".equals(hand.outcome());
        boolean sawFlop = flopDealt && !PRE_FLOP.equals(foldedOn);
        Position position = Position.of(hand.button(), hand.seats(), me);
        return new HandFacts(hand, position, played, raisedPreflop, couldReraise, reraised, betsAfter, callsAfter,
                couldCbet, cbet, facedCbet, foldedToCbet, sawFlop, showdown, showdown && hand.net() > 0, foldedOn);
    }

    /** Facts for many hands. */
    public static List<HandFacts> of(List<CoachHand> hands) {
        return hands.stream().map(HandFacts::of).toList();
    }
}
