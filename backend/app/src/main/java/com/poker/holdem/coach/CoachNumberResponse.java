package com.poker.holdem.coach;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One of the Coach's numbers.
 *
 * @param key     the metric (VPIP, PFR, …) or, for seats, the position (EARLY, MIDDLE, LATE, BLINDS)
 * @param value   the player's number (a percentage, or bets per call for AGGRESSION); null with no chances yet
 * @param sample  how many chances it's counted from (hands, decisions or showdowns)
 * @param enough  true once {@code sample} is big enough to read much into
 * @param low     the bottom of the range most winning players sit in
 * @param high    the top of that range
 */
public record CoachNumberResponse(
        String key,
        @Schema(nullable = true, types = {"number", "null"}) Double value,
        int sample,
        boolean enough,
        double low,
        double high) {
}
