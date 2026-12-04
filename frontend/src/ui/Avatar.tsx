import type { Avatar as AvatarKey } from '../core/api/types';
import { AVATAR_ART } from './avatars';

/**
 * A player's avatar in a circle. Falls back to their initials when there's no avatar (for
 * example before the profile has loaded). Decorative: give the surrounding control the label.
 */
export function Avatar({
  avatar,
  username,
  className = 'size-8',
}: {
  avatar?: AvatarKey | null;
  username?: string;
  /** Sets the size (e.g. `size-8`) plus any extra classes. */
  className?: string;
}) {
  const art = avatar ? AVATAR_ART[avatar] : undefined;
  if (!art) {
    return (
      <span
        className={`grid shrink-0 place-items-center rounded-full bg-[#2b3a4a] text-[13px] font-bold ${className}`}
        aria-hidden="true"
      >
        {username?.slice(0, 2).toUpperCase()}
      </span>
    );
  }
  return (
    <span
      className={`block shrink-0 overflow-hidden rounded-full ${className}`}
      style={{ background: art.bg }}
      aria-hidden="true"
    >
      <svg viewBox="0 0 64 64" className="size-full">
        {art.art}
      </svg>
    </span>
  );
}
