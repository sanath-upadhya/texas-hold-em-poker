package io.github.sanathupadhya.friends;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Whether players are online, and what they are doing, for their friends. The app provides it as a
 * bean if it knows; without one every friend shows offline with no "last seen".
 */
@FunctionalInterface
public interface FriendPresence {

    /** Each of these players' status; players left out count as {@link FriendStatus#OFFLINE}. */
    Map<UUID, FriendStatus> statusOf(Collection<UUID> userIds);
}
