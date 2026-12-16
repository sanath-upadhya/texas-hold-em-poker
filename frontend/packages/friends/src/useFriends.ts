import { useQuery } from '@tanstack/react-query';
import type { FriendsList } from './core/types.ts';
import { useFriendsConfig } from './config.ts';

/** The TanStack Query key of the friends list; set it from a change that returns the new list. */
export const FRIENDS_QUERY_KEY = ['friends'] as const;
/** The key prefix of player searches, dropped when friendships change. */
export const FRIEND_SEARCH_QUERY_KEY = ['friend-search'] as const;

const DEFAULT_POLL_SECONDS = 30;

/**
 * Your friends and friend requests, checked again every `pollSeconds` (friends-starter's
 * `friends.poll-interval`) and whenever the window regains focus. One query key, so every screen
 * that shows friends shares one request.
 */
export function useFriends() {
  const { api } = useFriendsConfig();
  return useQuery({
    queryKey: FRIENDS_QUERY_KEY,
    queryFn: api.list,
    refetchInterval: (query) => (query.state.data?.pollSeconds ?? DEFAULT_POLL_SECONDS) * 1000,
    // A dot is no reason to break the page: anything unexpected counts as no friends.
    select: (data): FriendsList =>
      Array.isArray(data?.friends) && Array.isArray(data.received) && Array.isArray(data.sent)
        ? data
        : { pollSeconds: DEFAULT_POLL_SECONDS, friends: [], received: [], sent: [] },
  });
}
