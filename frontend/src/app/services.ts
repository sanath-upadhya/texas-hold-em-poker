import { QueryClient } from '@tanstack/react-query';
import { createContext, useContext } from 'react';
import { useStore } from 'zustand';
import { createApiClient } from '../core/api/client';
import { createEndpoints, type Endpoints } from '../core/api/endpoints';
import { ApiError } from '../core/api/errors';
import { createAuthStore, type AuthState, type AuthStore } from '../core/auth/authStore';
import { browserTokenStorage, type TokenStorage } from '../core/auth/tokenStorage';
import {
  createTableConnection,
  sameOriginSocketUrl,
  type TableConnection,
} from '../core/table/tableConnection';

/** Everything the UI needs from the outside world, created once per app (or per test). */
export interface Services {
  auth: AuthStore;
  api: Endpoints;
  queryClient: QueryClient;
  /** Live table updates over one WebSocket. */
  tables: TableConnection;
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
  // Drop cached data and the table socket of the previous user on sign-out.
  auth.subscribe((state, prev) => {
    if (!state.token && prev.token) {
      queryClient.clear();
      tables.close();
    }
  });
  return { auth, api, queryClient, tables };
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
