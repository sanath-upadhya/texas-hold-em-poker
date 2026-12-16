import { useState, type ReactNode } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router';
import { useSession } from './useSession.ts';
import { useAuthConfig } from './config.ts';

/**
 * Routes that need a sign-in: signed-out visitors go to the sign-in page. `onRedirect` gets the
 * path they asked for first (to remember an invite link, say); signing in lands on `home`.
 * `children` render beside the page (a dialog every signed-in page needs, say).
 */
export function RequireAuth({
  onRedirect,
  children,
}: {
  onRedirect?: (pathname: string) => void;
  children?: ReactNode;
}) {
  const token = useSession((s) => s.token);
  const { pathname } = useLocation();
  const { paths } = useAuthConfig();
  if (!token) {
    onRedirect?.(pathname);
    return <Navigate to={paths.login} replace />;
  }
  return (
    <>
      <Outlet />
      {children}
    </>
  );
}

/**
 * The sign-in screens: visitors who arrive already signed in skip ahead to `home`. After signing
 * in on these pages the page navigates itself, so this guard doesn't race it (that would drop
 * navigation state such as a welcome message).
 */
export function GuestOnly() {
  const token = useSession((s) => s.token);
  const { paths } = useAuthConfig();
  const [signedInOnArrival] = useState(() => token !== null);
  if (signedInOnArrival && token) return <Navigate to={paths.home} replace />;
  return <Outlet />;
}
