package io.github.sanathupadhya.friends.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A friend. {@code online}: using the app now; {@code lastSeenAt}: when they last used the app
 * (null if unknown); {@code activity}: what they're doing now, if anything (also counts as online).
 */
public record FriendResponse(
        String username, @Schema(nullable = true, types = {"string", "null"}) String avatar, Instant since,
        boolean online,
        @Schema(nullable = true, types = {"string", "null"}, format = "date-time") Instant lastSeenAt,
        @Schema(nullable = true, types = {"object", "null"}) ActivityResponse activity) {}
