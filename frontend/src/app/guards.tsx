import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router';
import { isStaff } from '../core/analytics/analytics';
import { savePendingInvite } from '../core/privateTables/invite';
import { AcceptTermsGate } from '../features/legal/AcceptTermsDialog';
import { useAuth, useServices } from './services';

/**
 * Pages that need a login. Signed-out visitors go to /login. Signing in always lands in the lobby
 * (not the page they were on), so logging out and back in starts fresh. The one exception is an
 * invite link: its code is remembered, and the lobby sends the player on to it. Accounts that
 * haven't agreed to the current Terms are asked to first (`AcceptTermsGate`).
 */
export function RequireAuth() {
  const token = useAuth((s) => s.token);
  const { pathname } = useLocation();
  if (!token) {
    const invite = /^\/join\/([^/]+)/.exec(pathname);
    if (invite) savePendingInvite(decodeURIComponent(invite[1]));
    return <Navigate to="/login" replace />;
  }
  return (
    <>
      <Outlet />
      <AcceptTermsGate />
    </>
  );
}

/**
 * Login and register: visitors who arrive already signed in skip ahead to the lobby. After
 * signing in on these pages, the page navigates itself, so this guard must not race it (that
 * would drop navigation state such as the welcome message).
 */
export function GuestOnly() {
  const token = useAuth((s) => s.token);
  const [signedInOnArrival] = useState(() => token !== null);
  if (signedInOnArrival && token) return <Navigate to="/lobby" replace />;
  return <Outlet />;
}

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
