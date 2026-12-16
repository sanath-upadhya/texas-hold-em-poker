import { Link } from 'react-router';
import { useFriendsConfig } from './config.ts';
import { useFriends } from './useFriends.ts';

const SHOWN_AVATARS = 3;

/** A one-line notice (e.g. top of a lobby) when friend requests are waiting, linking to the friends list. */
export function FriendRequestsNotice() {
  const { Avatar, friendsPath } = useFriendsConfig();
  const received = useFriends().data?.received ?? [];
  if (received.length === 0) return null;
  const others = received.length - 1;
  return (
    <Link
      to={friendsPath}
      className="flex min-h-14 items-center gap-3 rounded-2xl border border-accent/50 bg-[color-mix(in_srgb,var(--color-accent)_8%,var(--color-surface))] px-4 py-2 hover:border-accent"
    >
      <span className="flex shrink-0 -space-x-2">
        {received.slice(0, SHOWN_AVATARS).map((r) => (
          <Avatar
            key={r.id}
            avatar={r.avatar}
            username={r.username}
            className="size-8 ring-2 ring-surface"
          />
        ))}
      </span>
      <span className="min-w-0 flex-1 text-[15px]">
        <strong>{received[0].username}</strong>
        {others > 0
          ? ` and ${others} other${others > 1 ? 's' : ''} want to be your friend`
          : ' wants to be your friend'}
      </span>
      <span className="text-[14px] font-semibold text-accent">View</span>
    </Link>
  );
}
