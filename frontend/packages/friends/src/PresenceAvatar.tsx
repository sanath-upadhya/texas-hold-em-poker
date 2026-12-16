import { isOnline, presenceText } from './core/presence.ts';
import type { Presence } from './core/types.ts';
import { useFriendsConfig } from './config.ts';

/** An avatar with a green dot at the bottom right while the player is online. */
export function PresenceAvatar({
  avatar,
  username,
  online,
  className = 'size-8',
  ring = 'ring-surface',
}: {
  avatar?: string | null;
  username: string;
  online: boolean;
  /** The avatar's size (e.g. `size-8`). */
  className?: string;
  /** The background around the dot, so it stands out (e.g. `ring-bg`). */
  ring?: string;
}) {
  const { Avatar } = useFriendsConfig();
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
  const { describeActivity } = useFriendsConfig();
  return (
    <span className={`truncate text-[13px] ${isOnline(presence) ? 'text-success' : 'text-muted'}`}>
      {presenceText(presence, describeActivity)}
    </span>
  );
}
