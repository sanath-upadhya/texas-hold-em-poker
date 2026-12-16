import { createContext, useContext, type ComponentType } from 'react';
import type { FriendsApi } from './core/api.ts';
import type { DescribeActivity } from './core/presence.ts';
import type { Friend } from './core/types.ts';

/** Props the app's avatar component gets: the avatar key, the name (for initials) and a size class. */
export interface FriendAvatarProps {
  avatar: string | null | undefined;
  username: string;
  /** The avatar's size (e.g. `size-8`) plus any extra classes. */
  className?: string;
}

/** What the friends screens need from the app. */
export interface FriendsConfig {
  api: FriendsApi;
  /** Draws a player's avatar (decorative: the screens label the controls around it). */
  Avatar: ComponentType<FriendAvatarProps>;
  /** Words for what a friend is doing (default: "At <place>", else "Busy"). */
  describeActivity?: DescribeActivity;
  /** Something to do with a friend, shown at the end of their row in the online card (e.g. Join). */
  FriendAction?: ComponentType<{ friend: Friend }>;
  /** Where the full friends list is, for the lobby notices (default `/profile#friends`). */
  friendsPath?: string;
}

export interface ResolvedConfig extends FriendsConfig {
  describeActivity: DescribeActivity;
  friendsPath: string;
}

export const FriendsContext = createContext<ResolvedConfig | null>(null);

export function useFriendsConfig(): ResolvedConfig {
  const config = useContext(FriendsContext);
  if (!config) throw new Error('Friends screens must be inside <FriendsProvider>');
  return config;
}
