import { useQuery } from '@tanstack/react-query';
import { Outlet } from 'react-router';
import { isStaff } from '../core/analytics/analytics';
import { useFriends } from '../features/friends/useFriends';
import { useInvitations } from '../features/private/useInvitations';
import { AppHeader } from './AppHeader';
import { useAuth, useServices } from './services';

/** Frame for every signed-in page: the header with tabs, then the page. */
export function AppLayout() {
  const { api, auth } = useServices();
  const cachedUser = useAuth((s) => s.user);
  // Shared with the lobby (same query key), so it's fetched once.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;
  const invitations = useInvitations();
  const friends = useFriends();

  return (
    <div className="flex flex-1 flex-col">
      <AppHeader
        username={user?.username}
        avatar={user?.avatar}
        balance={user?.chipBalance}
        invites={invitations.data?.length ?? 0}
        friendRequests={friends.data?.received.length ?? 0}
        staff={isStaff(user?.role)}
        admin={user?.role === 'ADMIN'}
        onLogout={() => auth.getState().signOut()}
      />
      <Outlet />
    </div>
  );
}
