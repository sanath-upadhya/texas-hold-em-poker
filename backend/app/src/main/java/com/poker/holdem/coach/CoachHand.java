package com.poker.holdem.coach;

import java.time.Instant;
import java.util.List;

/**
 * One hand a player played, real or practice, in the shape the Coach reads.
 *
 * @param id       the hand's id in the hands API: a real hand's id, or minus the practice hand's row id
 * @param button   the dealer seat
 * @param seat     the player's seat
 * @param seats    every seat dealt in
 * @param cards    the player's hole cards (codes)
 * @param board    the community cards dealt (codes)
 * @param actions  every move in order, blinds included
 * @param outcome  FOLDED, SHOWDOWN, MUCKED or WON_UNCONTESTED
 * @param net      chips won (positive) or lost
 */
public record CoachHand(long id, boolean practice, Instant playedAt, long bigBlind, int button, int seat,
                        List<Integer> seats, List<String> cards, List<String> board, List<Act> actions,
                        String outcome, long net) {

    /** A move: {@code amount} is the chips it put in (for RETURNED, the chips given back). */
    public record Act(int seat, String street, String type, long amount) {}
}
