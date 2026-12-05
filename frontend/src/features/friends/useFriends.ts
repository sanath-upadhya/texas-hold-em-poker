import { useQuery } from '@tanstack/react-query';
import { useServices } from '../../app/services';
import type { FriendsResponse } from '../../core/api/types';

const DEFAULT_POLL_SECONDS = 30;

/**
 * Your friends and friend requests, checked again every `pollSeconds` (the server's
 * `app.friends.poll-interval`) and whenever the window regains focus. Shared by the avatar dot,
 * the lobby notice and the profile's Friends card (one query key, so one request).
 */
export function useFriends() {
  const { api } = useServices();
  return useQuery({
    queryKey: ['friends'],
    queryFn: api.friends,
    refetchInterval: (query) => (query.state.data?.pollSeconds ?? DEFAULT_POLL_SECONDS) * 1000,
    // A dot is no reason to break the page: anything unexpected counts as no friends.
    select: (data): FriendsResponse =>
      Array.isArray(data?.friends) && Array.isArray(data.received) && Array.isArray(data.sent)
        ? data
        : { pollSeconds: DEFAULT_POLL_SECONDS, friends: [], received: [], sent: [] },
  });
}
