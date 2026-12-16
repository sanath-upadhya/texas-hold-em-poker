import { useQuery } from '@tanstack/react-query';
import { RequireAuth as RequireSignIn } from '@sanath-upadhya/auth';
import { Navigate, Outlet } from 'react-router';
import { isStaff } from '../core/analytics/analytics';
import { savePendingInvite } from '../core/privateTables/invite';
import { AcceptTermsGate } from '../features/legal/AcceptTermsDialog';
import { useServices } from './services';

/**
 * Pages that need a login (`@sanath-upadhya/auth`): signed-out visitors go to /login. Signing in
 * always lands in the lobby (not the page they were on), so logging out and back in starts fresh.
 * The one exception is an invite link: its code is remembered, and the lobby sends the player on
 * to it. Accounts that haven't agreed to the current Terms are asked to first (`AcceptTermsGate`).
 */
export function RequireAuth() {
  return (
    <RequireSignIn onRedirect={rememberInvite}>
      <AcceptTermsGate />
    </RequireSignIn>
  );
}

function rememberInvite(pathname: string) {
  const invite = /^\/join\/([^/]+)/.exec(pathname);
  if (invite) savePendingInvite(decodeURIComponent(invite[1]));
}

/** Login and register: visitors who arrive already signed in skip ahead to the lobby. */
export { GuestOnly } from '@sanath-upadhya/auth';

/**
 * Staff pages (Analytics): players are sent to the lobby. The server checks the role again on
 * every request, so this only decides what to show.
 */
export function RequireStaff() {
  const { api } = useServices();
  // Shared with the header (same query key), so it's fetched once.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  if (me.isPending) return <p className="px-4 py-6 text-muted">Loading…</p>;
  if (!isStaff(me.data?.role)) return <Navigate to="/lobby" replace />;
  return <Outlet />;
}

/** Admin pages: everyone else is sent to the lobby (the server checks the role again). */
export function RequireAdmin() {
  const { api } = useServices();
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  if (me.isPending) return <p className="px-4 py-6 text-muted">Loading…</p>;
  if (me.data?.role !== 'ADMIN') return <Navigate to="/lobby" replace />;
  return <Outlet />;
}
