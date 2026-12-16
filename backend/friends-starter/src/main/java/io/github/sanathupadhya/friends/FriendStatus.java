package io.github.sanathupadhya.friends;

import java.time.Instant;

/**
 * How a friend is doing right now, from the app's {@link FriendPresence}.
 *
 * @param online using the app now
 * @param lastSeenAt when they last used the app, or {@code null} if unknown
 * @param activity what they are doing, if the app says (being active counts as online too)
 */
public record FriendStatus(boolean online, Instant lastSeenAt, FriendActivity activity) {

    public static final FriendStatus OFFLINE = new FriendStatus(false, null, null);
}
