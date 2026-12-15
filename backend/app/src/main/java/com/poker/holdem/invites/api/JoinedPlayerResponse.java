package com.poker.holdem.invites.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A player who signed up through your invite. {@code username} and {@code avatar} are null for an
 * account deleted since. {@code fromTable}: they came through your private table's link.
 *
 * <p>The bonus: {@code bonus} is {@code WAITING} (counting {@code handsPlayed}), {@code PAID}
 * ({@code bonusChips}), {@code HELD} (being checked), {@code NOT_PAID} ({@code reason}: {@code SELF},
 * {@code CAP}, {@code INVITER_GONE}, {@code PLAYER_GONE}, {@code BONUS_OFF}) or {@code EXPIRED}.
 * A held invite's reason isn't shown to the player.
 */
public record JoinedPlayerResponse(
        @Schema(nullable = true, types = {"string", "null"}) String username,
        @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        Instant joinedAt, boolean fromTable,
        @Schema(allowableValues = {"WAITING", "PAID", "HELD", "NOT_PAID", "EXPIRED"}) String bonus,
        @Schema(nullable = true, types = {"string", "null"}) String reason,
        int handsPlayed,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long bonusChips) {}
