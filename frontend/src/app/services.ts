import { QueryClient } from '@tanstack/react-query';
import { createContext, useContext } from 'react';
import { useStore } from 'zustand';
import { createChatMutesApi, type ChatMutesApi } from '@sanath-upadhya/chat';
import { createFriendsApi, type FriendsApi } from '@sanath-upadhya/friends';
import { createApiClient } from '../core/api/client';
import { createEndpoints, type Endpoints } from '../core/api/endpoints';
import { ApiError } from '../core/api/errors';
import type { AuthApi } from '@sanath-upadhya/auth';
import {
  browserTokenStorage,
  createAuthStore,
  type AuthState,
  type AuthStore,
  type TokenStorage,
} from '../core/auth/authStore';
import { createGameAuthApi } from '../core/auth/gameAuthApi';
import type { UserResponse } from '../core/api/types';
import { createTourStore, type TourState, type TourStore } from '../core/tour/tourStore';
import {
  createTableConnection,
  sameOriginSocketUrl,
  type TableConnection,
} from '../core/table/tableConnection';

/** Everything the UI needs from the outside world, created once per app (or per test). */
export interface Services {
  auth: AuthStore;
  api: Endpoints;
  /** Sign-in, sign-up and password reset, for `@sanath-upadhya/auth`. */
  authApi: AuthApi<UserResponse>;
  /** Friends (friends-starter's `/api/friends`), for `@sanath-upadhya/friends`. */
  friends: FriendsApi;
  /** Chat mutes (chat-starter's `/api/chat/mutes`), for `@sanath-upadhya/chat`. */
  chatMutes: ChatMutesApi;
  queryClient: QueryClient;
  /** Live table updates over one WebSocket. */
  tables: TableConnection;
  /** The guided tour running now, if any. */
  tour: TourStore;
}

export function createServices(storage: TokenStorage = browserTokenStorage): Services {
  const auth = createAuthStore(storage);
  const client = createApiClient({
    getToken: () => auth.getState().token,
    onUnauthorized: () => auth.getState().signOut(),
  });
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        // Don't retry client errors (401, 404, ...): retrying won't change the answer.
        retry: (failures, error) =>
          !(error instanceof ApiError && error.status < 500) && failures < 2,
      },
    },
  });
  const api = createEndpoints(client);
  const tables = createTableConnection({
    getTicket: async () => (await api.socketTicket()).ticket,
    socketUrl: sameOriginSocketUrl,
  });
  const tour = createTourStore();
  // Drop cached data, the table socket and any tour of the previous user on sign-out.
  auth.subscribe((state, prev) => {
    if (!state.token && prev.token) {
      queryClient.clear();
      tables.close();
      tour.getState().close();
    }
  });
  return {
    auth,
    api,
    authApi: createGameAuthApi(api),
    friends: createFriendsApi(client),
    chatMutes: createChatMutesApi(client),
    queryClient,
    tables,
    tour,
  };
}

export const ServicesContext = createContext<Services | null>(null);

export function useServices(): Services {
  const services = useContext(ServicesContext);
  if (!services) throw new Error('useServices must be used inside <AppProviders>');
  return services;
}

export function useAuth<T>(selector: (state: AuthState) => T): T {
  return useStore(useServices().auth, selector);
}

export function useTour<T>(selector: (state: TourState) => T): T {
  return useStore(useServices().tour, selector);
}
