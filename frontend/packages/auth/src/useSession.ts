import { useStore } from 'zustand';
import { useAuthConfig } from './config.ts';
import type { AuthState } from './core/store.ts';

/** Reads the session store (e.g. `useSession((s) => s.token)`). */
export function useSession<T, U = unknown>(selector: (state: AuthState<U>) => T): T {
  const { store } = useAuthConfig();
  return useStore(store, selector as (state: AuthState<unknown>) => T);
}
