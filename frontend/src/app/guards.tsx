import { useState } from 'react';
import { Navigate, Outlet } from 'react-router';
import { useAuth } from './services';

/**
 * Pages that need a login. Signed-out visitors go to /login. Signing in always lands in the lobby
 * (not the page they were on), so logging out and back in starts fresh.
 */
export function RequireAuth() {
  const token = useAuth((s) => s.token);
  if (!token) return <Navigate to="/login" replace />;
  return <Outlet />;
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
