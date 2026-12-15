package com.poker.holdem.history;

import com.poker.holdem.model.BettingRound;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.HandOutcome;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * A player in a past hand.
 *
 * @param name      their username, or "Deleted player" if the account was deleted
 * @param avatar    null for a deleted player
 * @param deleted   true if the account was deleted
 * @param you       true for the user viewing the hand
 * @param position  BTN, SB, BB, UTG, … CO
 * @param cards     their hole cards; null unless it's you or they showed them
 * @param outcome   FOLDED, SHOWDOWN (showed), MUCKED or WON_UNCONTESTED
 * @param foldedOn  the street they folded on; null unless they folded
 * @param handName  their hand, like "Pair of Kings"; null unless their cards are visible and they
 *                  reached showdown or showed
 * @param netResult chips won (positive) or lost (negative)
 */
public record HandPlayerResponse(
        int seat,
        String name,
        @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        boolean deleted,
        boolean you,
        String position,
        long startingStack,
        @Schema(nullable = true, types = {"array", "null"}) List<String> cards,
        HandOutcome outcome,
        @Schema(nullable = true, types = {"string", "null"}) BettingRound foldedOn,
        @Schema(nullable = true, types = {"string", "null"}) String handName,
        long netResult) {
}
