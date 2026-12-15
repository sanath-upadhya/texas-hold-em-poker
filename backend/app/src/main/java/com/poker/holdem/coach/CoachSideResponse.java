package com.poker.holdem.coach;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * One kind of hands (real or practice) for the practice vs real comparison.
 *
 * @param bb100 big blinds won per 100 hands; null without hands
 */
public record CoachSideResponse(
        int hands,
        @Schema(nullable = true, types = {"number", "null"}) Double bb100,
        List<CoachNumberResponse> numbers) {
}
