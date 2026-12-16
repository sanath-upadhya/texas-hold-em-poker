import { FriendsProvider } from '@sanath-upadhya/friends';
import { QueryClientProvider } from '@tanstack/react-query';
import { useMemo, type ReactNode } from 'react';
import { gameFriendsConfig } from '../features/friends/gameFriends';
import { ServicesContext, type Services } from './services';

export function AppProviders({ services, children }: { services: Services; children: ReactNode }) {
  const friends = useMemo(() => gameFriendsConfig(services.friends), [services.friends]);
  return (
    <ServicesContext.Provider value={services}>
      <QueryClientProvider client={services.queryClient}>
        <FriendsProvider config={friends}>{children}</FriendsProvider>
      </QueryClientProvider>
    </ServicesContext.Provider>
  );
}
