package com.poker.holdem.invites.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A player who signed up through your invite. {@code username} and {@code avatar} are null for an
 * account deleted since. {@code fromTable}: they came through your private table's link.
 */
public record JoinedPlayerResponse(
        @Schema(nullable = true, types = {"string", "null"}) String username,
        @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        Instant joinedAt, boolean fromTable) {}
