package io.github.sanathupadhya.friends;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Friends, under {@code friends}.
 *
 * @param maxFriends most friends a player can have (default 200)
 * @param maxWaitingRequests most friend requests a player can have sent and waiting for an answer (default 50)
 * @param pollInterval how often the app should check for new friend requests, sent to it as
 *     {@code pollSeconds} (default 30 s)
 * @param web whether to serve the REST API under {@code /api/friends} (default true)
 */
@ConfigurationProperties("friends")
public record FriendProperties(Integer maxFriends, Integer maxWaitingRequests, Duration pollInterval,
                               Boolean web) {

    public FriendProperties {
        maxFriends = maxFriends == null ? 200 : maxFriends;
        maxWaitingRequests = maxWaitingRequests == null ? 50 : maxWaitingRequests;
        pollInterval = pollInterval == null ? Duration.ofSeconds(30) : pollInterval;
        web = web == null || web;
        if (maxFriends < 1 || maxWaitingRequests < 1 || pollInterval.toSeconds() < 1) {
            throw new IllegalArgumentException(
                    "friends: max-friends, max-waiting-requests and poll-interval must be positive");
        }
    }
}
