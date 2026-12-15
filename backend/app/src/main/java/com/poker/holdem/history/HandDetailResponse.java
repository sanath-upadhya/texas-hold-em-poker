package com.poker.holdem.history;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * One hand, as the user who played in it may see it.
 *
 * @param privateTable true if the hand was played at a private table (it doesn't count on the leaderboard)
 * @param practice   true for a practice hand against bots (its id is negative; {@code handNumber} is 0)
 * @param speed      the table's clock speed name, like "Normal"; null for tables without one
 * @param board      the community cards dealt, in order
 * @param pot        all the chips that were in the pots
 * @param players    everyone dealt in, by seat
 * @param actions    every move in order, including blinds, antes and returned bets
 * @param olderId    the user's previous hand, or null
 * @param newerId    the user's next hand, or null
 */
public record HandDetailResponse(
        long id,
        String tableName,
        boolean privateTable,
        boolean practice,
        int handNumber,
        long smallBlind,
        long bigBlind,
        long ante,
        @Schema(nullable = true, types = {"string", "null"}) String speed,
        Instant startedAt,
        Instant endedAt,
        List<String> board,
        long pot,
        List<HandPlayerResponse> players,
        List<HandActionResponse> actions,
        List<HandPotResponse> pots,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long olderId,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long newerId) {
}
