package io.github.sanathupadhya.friends.web;

import io.github.sanathupadhya.friends.Friends.Relation;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A player a friend search found and how they stand with you: NONE, FRIEND, REQUEST_SENT (waiting
 * for their answer) or REQUEST_RECEIVED (waiting for yours). {@code avatar} is the app's avatar key.
 */
public record FoundPlayerResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) String avatar, Relation relation) {}
