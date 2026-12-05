package com.poker.holdem.friends.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A friend request waiting for an answer: from {@code username} (received) or to them (sent). */
public record FriendRequestResponse(
        long id, String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        Instant sentAt) {}
