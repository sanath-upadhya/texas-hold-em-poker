package com.poker.holdem.coach;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/**
 * One week of the trend (weeks start Monday, UTC). Numbers are null in a week without hands.
 *
 * @param bb100 big blinds won per 100 hands
 */
public record CoachWeekResponse(
        LocalDate weekStart,
        int hands,
        @Schema(nullable = true, types = {"number", "null"}) Double vpip,
        @Schema(nullable = true, types = {"number", "null"}) Double pfr,
        @Schema(nullable = true, types = {"number", "null"}) Double bb100) {
}
