package com.poker.holdem.table.api;

import com.poker.holdem.table.bots.Coach;

/**
 * The coach's note on the viewer's last move at a practice table.
 *
 * @param amount the "raise to" total of a BET, RAISE or ALL_IN, the chips added for CALL, else 0
 * @param suggestedAmount the same for the move the coach suggested
 * @param cost about how many chips the move gave up on average compared with the suggestion (0
 *     when that can't be told, such as a missed value bet)
 * @param winPercent and {@code neededPercent}: the numbers the hint showed
 */
public record CoachNoteResponse(int handNumber, String street, Coach.Move played, long amount,
                                Coach.Move suggested, long suggestedAmount, Coach.Verdict verdict, long cost,
                                int winPercent, int neededPercent) {}
