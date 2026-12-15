package com.poker.holdem.friends.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A friend. {@code online}: using the app in the last couple of minutes, or playing;
 * {@code lastSeenAt}: when they last used the app (null if never since this was added);
 * {@code playing}: where they're playing now, if anywhere.
 */
public record FriendResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar, Instant since,
        boolean online,
        @Schema(nullable = true, types = {"string", "null"}, format = "date-time") Instant lastSeenAt,
        @Schema(nullable = true, types = {"object", "null"}) PlayingResponse playing) {}
