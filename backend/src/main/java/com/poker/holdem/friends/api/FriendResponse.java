package com.poker.holdem.friends.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** One of your friends, and since when. */
public record FriendResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar, Instant since) {}
