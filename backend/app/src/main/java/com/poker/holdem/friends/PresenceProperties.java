package com.poker.holdem.friends;

import io.github.sanathupadhya.friends.FriendProperties;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Online status for friends, under {@code app.presence}.
 *
 * @param onlineWindow a player seen within this long counts as online
 * @param lastSeenInterval {@code users.last_seen_at} is written at most this often per player
 */
@ConfigurationProperties("app.presence")
public record PresenceProperties(Duration onlineWindow, Duration lastSeenInterval) {

    public PresenceProperties {
        onlineWindow = onlineWindow == null ? Duration.ofMinutes(2) : onlineWindow;
        lastSeenInterval = lastSeenInterval == null ? Duration.ofMinutes(1) : lastSeenInterval;
        if (lastSeenInterval.isNegative()) {
            throw new IllegalArgumentException("app.presence.last-seen-interval must not be negative");
        }
    }

    /** An open app checks friends every poll-interval, which must keep it online. */
    void check(FriendProperties friends) {
        if (onlineWindow.compareTo(lastSeenInterval.plus(friends.pollInterval())) <= 0) {
            throw new IllegalArgumentException(
                    "app.presence.online-window must be longer than last-seen-interval + friends.poll-interval");
        }
    }
}
