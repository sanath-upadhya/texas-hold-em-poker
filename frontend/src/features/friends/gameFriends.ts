import type { FriendActivity, FriendsApi, FriendsConfig } from '@sanath-upadhya/friends';
import { FriendAvatar, JoinFriend } from './FriendPresence';

/** "Playing at Main Street 1", "At a private table" or "Practicing" (the server's table kinds). */
export function describeTableActivity(activity: FriendActivity): string {
  if (activity.kind === 'PUBLIC') return `Playing at ${activity.placeName}`;
  if (activity.kind === 'PRIVATE') return 'At a private table';
  if (activity.kind === 'PRACTICE') return 'Practicing';
  return 'Online';
}

/** How the friends package (`@sanath-upadhya/friends`) fits the game. */
export function gameFriendsConfig(api: FriendsApi): FriendsConfig {
  return {
    api,
    Avatar: FriendAvatar,
    describeActivity: describeTableActivity,
    FriendAction: JoinFriend,
    friendsPath: '/profile#friends',
  };
}
