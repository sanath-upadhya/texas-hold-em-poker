import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { byPresence, isOnline } from './core/presence.ts';
import { useFriendsConfig } from './config.ts';
import { PresenceAvatar, PresenceLine } from './PresenceAvatar.tsx';
import { useFriends } from './useFriends.ts';

const SHOWN = 4;

/**
 * Your friends who are online now (e.g. in a lobby), busy ones first, each with the app's
 * `FriendAction` (e.g. Join), and an optional `footer` line. Hidden when nobody is online.
 */
export function FriendsOnline({ footer }: { footer?: ReactNode }) {
  const { FriendAction, friendsPath } = useFriendsConfig();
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
          to={friendsPath}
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
            {FriendAction && <FriendAction friend={f} />}
          </li>
        ))}
      </ul>
      {more > 0 && (
        <Link to={friendsPath} className="min-h-11 py-3 text-[13px] text-muted hover:text-text">
          and {more} more online
        </Link>
      )}
      {footer}
    </section>
  );
}
