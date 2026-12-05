import { useQuery } from '@tanstack/react-query';
import { useServices } from '../../app/services';

const DEFAULT_POLL_SECONDS = 30;

/**
 * Invites waiting for the signed-in player, checked again every `pollSeconds` (the server's
 * `app.private-tables.invite-poll-interval`) and whenever the window regains focus. Shared by the
 * Lobby tab badge and the lobby's invite cards (one query key, so one request).
 */
export function useInvitations() {
  const { api } = useServices();
  return useQuery({
    queryKey: ['invitations'],
    queryFn: api.invitations,
    refetchInterval: (query) => (query.state.data?.pollSeconds ?? DEFAULT_POLL_SECONDS) * 1000,
    // A badge is no reason to break the page: anything unexpected counts as no invites.
    select: (data) => (Array.isArray(data?.invites) ? data.invites : []),
  });
}
