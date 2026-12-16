import { Link } from 'react-router';
import type { Avatar as AvatarKey, FriendResponse } from '../../core/api/types';
import { Avatar } from '../../ui/Avatar';
import { isOnline, presenceText, type Presence } from './presence';

/** An avatar with a green dot at the bottom right while the player is online. */
export function PresenceAvatar({
  avatar,
  username,
  online,
  className = 'size-8',
  ring = 'ring-surface',
}: {
  avatar?: AvatarKey | null;
  username: string;
  online: boolean;
  /** The avatar's size (e.g. `size-8`). */
  className?: string;
  /** The background around the dot, so it stands out (e.g. `ring-bg`). */
  ring?: string;
}) {
  return (
    <span className="relative shrink-0">
      <Avatar avatar={avatar} username={username} className={className} />
      {online && (
        <span
          className={`absolute -bottom-0.5 -right-0.5 size-3 rounded-full bg-success ring-2 ${ring}`}
          aria-hidden="true"
        />
      )}
    </span>
  );
}

/** The status line under a friend's name: green while online. */
export function PresenceLine({ presence }: { presence: Presence }) {
  return (
    <span className={`truncate text-[13px] ${isOnline(presence) ? 'text-success' : 'text-muted'}`}>
      {presenceText(presence)}
    </span>
  );
}

/** Join, for a friend playing at a public table: opens that table. */
export function JoinFriend({ friend }: { friend: Pick<FriendResponse, 'username' | 'activity'> }) {
  const playing = friend.activity;
  if (playing?.kind !== 'PUBLIC' || playing.placeId == null) return null;
  return (
    <Link
      to={`/tables/${playing.placeId}`}
      aria-label={`Join ${friend.username} at ${playing.placeName}`}
      className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-4 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
    >
      Join
    </Link>
  );
}
