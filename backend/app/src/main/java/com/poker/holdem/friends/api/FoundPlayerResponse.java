package com.poker.holdem.friends.api;

import com.poker.holdem.friends.Friends.Relation;
import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A player a friend search found and how they stand with you: NONE, FRIEND, REQUEST_SENT (waiting
 * for their answer) or REQUEST_RECEIVED (waiting for yours).
 */
public record FoundPlayerResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar, Relation relation) {}
