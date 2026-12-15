package com.poker.holdem.coach;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * The Coach page: how the player plays and what to work on, from their own hands.
 *
 * @param source    REAL (public and private tables), PRACTICE or BOTH
 * @param period    30, 90 (days) or ALL
 * @param hands     hands it's based on
 * @param minHands  hands needed before the page says much; below it most fields are empty
 * @param style     TIGHT_AGGRESSIVE, LOOSE_AGGRESSIVE, TIGHT_PASSIVE or LOOSE_PASSIVE; null with too few hands
 * @param bb100     big blinds won per 100 hands; null without hands
 * @param numbers   every metric, in a fixed order
 * @param seats     hands played (VPIP) from each position
 * @param leaks     things to work on, most important first (at most three)
 * @param strengths metrics already in the winning range, best first
 * @param compare   real vs practice, over the same period (whatever {@code source} is)
 * @param trend     the last 12 weeks, oldest first, for {@code source} (the period doesn't apply)
 */
public record CoachReportResponse(
        String source,
        String period,
        int hands,
        int minHands,
        @Schema(nullable = true, types = {"string", "null"}) String style,
        @Schema(nullable = true, types = {"number", "null"}) Double bb100,
        List<CoachNumberResponse> numbers,
        List<CoachNumberResponse> seats,
        List<CoachLeakResponse> leaks,
        List<String> strengths,
        CoachCompareResponse compare,
        List<CoachWeekResponse> trend) {

    /** Real and practice hands side by side. */
    public record CoachCompareResponse(CoachSideResponse real, CoachSideResponse practice) {}
}
