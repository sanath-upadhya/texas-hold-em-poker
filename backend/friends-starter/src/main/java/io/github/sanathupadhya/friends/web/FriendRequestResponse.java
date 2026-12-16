package io.github.sanathupadhya.friends.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A friend request waiting for an answer: from {@code username} (received) or to them (sent). */
public record FriendRequestResponse(
        long id, String username, @Schema(nullable = true, types = {"string", "null"}) String avatar,
        Instant sentAt) {}
