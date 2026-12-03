import { useState } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router';
import { useAuth } from './services';

/** Pages that need a login. Signed-out visitors go to /login and come back afterwards. */
export function RequireAuth() {
  const token = useAuth((s) => s.token);
  const location = useLocation();
  if (!token) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  return <Outlet />;
}

/**
 * Login and register: visitors who arrive already signed in skip ahead (to where they were
 * heading, else the lobby). After signing in on these pages, the page navigates itself, so this
 * guard must not race it (that would drop navigation state such as the welcome message).
 */
export function GuestOnly() {
  const token = useAuth((s) => s.token);
  const location = useLocation();
  const [signedInOnArrival] = useState(() => token !== null);
  const from = (location.state as { from?: string } | null)?.from ?? '/lobby';
  if (signedInOnArrival && token) return <Navigate to={from} replace />;
  return <Outlet />;
}
