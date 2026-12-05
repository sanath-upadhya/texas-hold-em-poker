import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { useServices } from '../../app/services';
import { JoinFriend, PresenceAvatar, PresenceLine } from './FriendPresence';
import { byPresence, isOnline } from './presence';
import { useFriends } from './useFriends';

const SHOWN = 4;

/**
 * In the lobby: your friends who are online now, playing ones first, with Join for a friend at a
 * public table, and a reminder while you appear offline. Hidden when nobody is online.
 */
export function LobbyFriendsOnline() {
  const { api } = useServices();
  const me = useQuery({ queryKey: ['me'], queryFn: api.me }).data;
  const friends = useFriends().data?.friends ?? [];
  const online = friends.filter(isOnline).sort(byPresence);
  if (online.length === 0) return null;
  const more = online.length - SHOWN;
  return (
    <section
      aria-labelledby="friends-online"
      className="flex flex-col gap-2 rounded-2xl border border-border bg-surface p-4"
    >
      <div className="flex items-center justify-between gap-3">
        <h2
          id="friends-online"
          className="flex items-center gap-2 text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
        >
          <span className="size-2 rounded-full bg-success" aria-hidden="true" />
          Friends online · {online.length}
        </h2>
        <Link
          to="/profile#friends"
          className="inline-flex min-h-11 items-center text-[14px] font-semibold text-accent"
        >
          All friends
        </Link>
      </div>
      <ul aria-label="Friends online" className="grid gap-x-6 sm:grid-cols-2">
        {online.slice(0, SHOWN).map((f) => (
          <li key={f.username} className="flex min-h-14 items-center gap-3">
            <PresenceAvatar avatar={f.avatar} username={f.username} online className="size-9" />
            <div className="flex min-w-0 flex-1 flex-col">
              <span className="truncate text-[15px] font-medium">{f.username}</span>
              <PresenceLine presence={f} />
            </div>
            <JoinFriend friend={f} />
          </li>
        ))}
      </ul>
      {more > 0 && (
        <Link
          to="/profile#friends"
          className="min-h-11 py-3 text-[13px] text-muted hover:text-text"
        >
          and {more} more online
        </Link>
      )}
      {me?.appearOffline && (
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
      )}
    </section>
  );
}
