import { useQuery } from '@tanstack/react-query';
import { Outlet } from 'react-router';
import { AppHeader } from './AppHeader';
import { useAuth, useServices } from './services';

/** Frame for every signed-in page: the header with tabs, then the page. */
export function AppLayout() {
  const { api, auth } = useServices();
  const cachedUser = useAuth((s) => s.user);
  // Shared with the lobby (same query key), so it's fetched once.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;

  return (
    <div className="flex flex-1 flex-col">
      <AppHeader
        username={user?.username}
        avatar={user?.avatar}
        balance={user?.chipBalance}
        onLogout={() => auth.getState().signOut()}
      />
      <Outlet />
    </div>
  );
}
