import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { useServices } from '../../app/services';

/** Under the lobby's Friends online card while you appear offline. */
export function AppearOfflineReminder() {
  const { api } = useServices();
  const me = useQuery({ queryKey: ['me'], queryFn: api.me }).data;
  if (!me?.appearOffline) return null;
  return (
    <p className="flex flex-wrap items-center gap-x-2 border-t border-border pt-2 text-[13px] text-muted">
      <span className="size-2 rounded-full bg-muted" aria-hidden="true" />
      You appear offline to friends.
      <Link
        to="/profile#friends"
        className="inline-flex min-h-11 items-center font-semibold text-accent"
      >
        Change
      </Link>
    </p>
  );
}
