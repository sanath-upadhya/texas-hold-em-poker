package com.poker.holdem.friends;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Friends, under {@code app.friends}.
 *
 * @param maxFriends most friends a player can have
 * @param maxWaitingRequests most friend requests a player can have sent and waiting for an answer
 * @param pollInterval how often the app checks for new friend requests (sent to the app)
 */
@ConfigurationProperties("app.friends")
public record FriendProperties(Integer maxFriends, Integer maxWaitingRequests, Duration pollInterval) {

    public FriendProperties {
        maxFriends = maxFriends == null ? 200 : maxFriends;
        maxWaitingRequests = maxWaitingRequests == null ? 50 : maxWaitingRequests;
        pollInterval = pollInterval == null ? Duration.ofSeconds(30) : pollInterval;
        if (maxFriends < 1 || maxWaitingRequests < 1 || pollInterval.toSeconds() < 1) {
            throw new IllegalArgumentException(
                    "app.friends: max-friends, max-waiting-requests and poll-interval must be positive");
        }
    }
}
