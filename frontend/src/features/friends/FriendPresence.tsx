import type { Friend, FriendAvatarProps } from '@sanath-upadhya/friends';
import { Link } from 'react-router';
import type { Avatar as AvatarKey } from '../../core/api/types';
import { Avatar } from '../../ui/Avatar';

/** The game's avatar art, for the friends screens. */
export function FriendAvatar({ avatar, ...rest }: FriendAvatarProps) {
  return <Avatar avatar={avatar as AvatarKey | null | undefined} {...rest} />;
}

/** Join, for a friend playing at a public table: opens that table. */
export function JoinFriend({ friend }: { friend: Friend }) {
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
