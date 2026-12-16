package io.github.sanathupadhya.friends.web;

import java.util.List;

/**
 * Your friends (A to Z), the requests waiting for your answer and the ones you sent (newest
 * first), and how often to check for new requests.
 */
public record FriendsResponse(long pollSeconds, List<FriendResponse> friends, List<FriendRequestResponse> received,
                              List<FriendRequestResponse> sent) {}
