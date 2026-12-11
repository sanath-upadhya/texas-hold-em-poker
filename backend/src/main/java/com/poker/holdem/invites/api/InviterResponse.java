package com.poker.holdem.invites.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Who an invite code is from, for the sign-up page. {@code tableName} is set for a private
 * table's link (the inviter is its host), null for a player's own invite.
 */
public record InviterResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        @Schema(nullable = true, types = {"string", "null"}) String tableName) {}
