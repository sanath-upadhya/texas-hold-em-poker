package io.github.sanathupadhya.friends.web;

import io.github.sanathupadhya.friends.FriendActivity;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a friend is doing, in the app's words: {@code kind} (the poker site: PUBLIC, PRIVATE or
 * PRACTICE table) and, when you can follow them there, the place's id and name.
 */
public record ActivityResponse(
        String kind,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long placeId,
        @Schema(nullable = true, types = {"string", "null"}) String placeName) {

    static ActivityResponse of(FriendActivity activity) {
        return activity == null ? null : new ActivityResponse(activity.kind(), activity.placeId(), activity.placeName());
    }
}
