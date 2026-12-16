import type { ReactNode } from 'react';
import { FriendsContext, type FriendsConfig, type ResolvedConfig } from './config.ts';
import { defaultDescribeActivity } from './core/presence.ts';

/** Gives the friends screens your API, avatar and words. Put it inside your QueryClientProvider. */
export function FriendsProvider({
  config,
  children,
}: {
  config: FriendsConfig;
  children: ReactNode;
}) {
  const value: ResolvedConfig = {
    ...config,
    describeActivity: config.describeActivity ?? defaultDescribeActivity,
    friendsPath: config.friendsPath ?? '/profile#friends',
  };
  return <FriendsContext.Provider value={value}>{children}</FriendsContext.Provider>;
}
