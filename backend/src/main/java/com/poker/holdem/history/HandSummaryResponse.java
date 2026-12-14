package com.poker.holdem.history;

import com.poker.holdem.model.BettingRound;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * One of the user's hands in their history list.
 *
 * @param privateTable true if the hand was played at a private table (it doesn't count on the leaderboard)
 * @param practice  true for a practice hand against bots (its id is negative; kept 90 days)
 * @param holeCards the user's own two cards
 * @param foldedOn  the street the user folded on; null unless {@code result} is FOLDED
 * @param handName  the user's hand at showdown, like "Pair of Kings"; null if they didn't reach it
 * @param pot       all the chips that were in the pots
 * @param netResult chips the user won (positive) or lost (negative) in this hand
 */
public record HandSummaryResponse(
        long id,
        String tableName,
        boolean privateTable,
        boolean practice,
        long smallBlind,
        long bigBlind,
        long ante,
        Instant endedAt,
        List<String> holeCards,
        HandResult result,
        @Schema(nullable = true, types = {"string", "null"}) BettingRound foldedOn,
        @Schema(nullable = true, types = {"string", "null"}) String handName,
        long pot,
        long netResult) {
}
