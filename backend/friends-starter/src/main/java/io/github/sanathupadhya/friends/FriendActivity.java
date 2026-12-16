package io.github.sanathupadhya.friends;

import java.util.Objects;

/**
 * What a friend is doing, in the app's own words: a {@code kind} the app's frontend knows (the
 * poker site uses {@code PUBLIC}, {@code PRIVATE} and {@code PRACTICE} tables) and, when friends
 * may follow them there, the place's id and name.
 */
public record FriendActivity(String kind, Long placeId, String placeName) {

    public FriendActivity {
        Objects.requireNonNull(kind, "kind");
    }
}
