package com.poker.holdem.history;

/**
 * Totals over all of the user's hands.
 *
 * @param handsWon  hands where the user won at least part of a pot
 * @param netResult chips won minus chips lost
 */
public record HandStatsResponse(long handsPlayed, long handsWon, long netResult) {
}
