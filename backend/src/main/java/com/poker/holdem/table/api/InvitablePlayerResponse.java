package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A player the host's search found. {@code member}: at the table already (joined by link or
 * invite); {@code invited}: an invite is waiting for their answer.
 */
public record InvitablePlayerResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        boolean member, boolean invited) {}
