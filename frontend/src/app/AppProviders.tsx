import { AuthProvider } from '@sanath-upadhya/auth';
import { FriendsProvider } from '@sanath-upadhya/friends';
import { QueryClientProvider } from '@tanstack/react-query';
import { useMemo, type ReactNode } from 'react';
import { gameAuthConfig } from '../features/auth/gameAuth';
import { gameFriendsConfig } from '../features/friends/gameFriends';
import { ServicesContext, type Services } from './services';

export function AppProviders({ services, children }: { services: Services; children: ReactNode }) {
  const friends = useMemo(() => gameFriendsConfig(services.friends), [services.friends]);
  const auth = useMemo(
    () => gameAuthConfig(services.authApi, services.auth),
    [services.authApi, services.auth],
  );
  return (
    <ServicesContext.Provider value={services}>
      <QueryClientProvider client={services.queryClient}>
        <AuthProvider config={auth}>
          <FriendsProvider config={friends}>{children}</FriendsProvider>
        </AuthProvider>
      </QueryClientProvider>
    </ServicesContext.Provider>
  );
}
