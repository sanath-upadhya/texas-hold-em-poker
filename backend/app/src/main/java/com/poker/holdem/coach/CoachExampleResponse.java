package com.poker.holdem.coach;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * A hand where a leak showed, to open on the hand page.
 *
 * @param handId    the id for {@code /api/hands/{id}} (negative for a practice hand)
 * @param cards     the player's hole cards
 * @param position  EARLY, MIDDLE, LATE or BLINDS
 * @param foldedOn  the street the player folded on, or null
 * @param showdown  true if the player reached showdown
 * @param net       chips won (positive) or lost
 */
public record CoachExampleResponse(
        long handId,
        boolean practice,
        Instant playedAt,
        List<String> cards,
        Position position,
        @Schema(nullable = true, types = {"string", "null"}) String foldedOn,
        boolean showdown,
        long net) {
}
