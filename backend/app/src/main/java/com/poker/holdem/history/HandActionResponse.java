package com.poker.holdem.history;

import com.poker.holdem.model.BettingRound;
import com.poker.holdem.persistence.entity.HandActionType;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One move in a past hand.
 *
 * @param amount      chips this move put in (for RETURNED: the chips given back)
 * @param streetTotal the player's bet this street afterwards ("raises to"); null for antes,
 *                    returned bets and hands saved before this was recorded
 */
public record HandActionResponse(
        int seat,
        BettingRound street,
        HandActionType type,
        long amount,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long streetTotal) {
}
