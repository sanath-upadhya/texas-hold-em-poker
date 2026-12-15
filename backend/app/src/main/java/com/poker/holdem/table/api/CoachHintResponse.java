package com.poker.holdem.table.api;

import com.poker.holdem.table.bots.Coach;
import java.util.List;

/**
 * The coach's advice for the viewer's turn at a practice table.
 *
 * @param winPercent the chance of winning (ties shared) against the hands the bots likely hold
 * @param neededPercent the share of the pot after calling that a call costs (0 if nothing to call)
 * @param amount the "raise to" total for BET, RAISE and ALL_IN, the chips for CALL, else 0
 * @param made what the hole cards make with the board ({@code PREFLOP} before the flop)
 * @param startingTopPercent where the hole cards rank among all starting hands (top N%)
 * @param opponents players still in the hand against the viewer
 * @param reads opponents whose betting narrowed what they likely hold: about the best
 *     {@code topPercent}% of hands
 */
public record CoachHintResponse(int handNumber, String street, int winPercent, int neededPercent, Coach.Move move,
                                long amount, Coach.Reason reason, Coach.Made made, Coach.Draw draw,
                                int startingTopPercent, int opponents, long pot, long callAmount,
                                List<CoachReadResponse> reads) {}
