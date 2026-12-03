import { createStore } from 'zustand/vanilla';
import type { AuthResponse, UserResponse } from '../api/types';
import type { TokenStorage } from './tokenStorage';

export interface AuthState {
  token: string | null;
  expiresAt: number | null;
  /** The user from the last login/register; refreshed from /api/users/me by the UI. */
  user: UserResponse | null;
  signIn: (auth: AuthResponse) => void;
  signOut: () => void;
}

/**
 * Login state, independent of React. Restores a saved session on creation (unless it has
 * expired) and signs out automatically when the token expires.
 */
export function createAuthStore(storage: TokenStorage, now: () => number = Date.now) {
  let expiryTimer: ReturnType<typeof setTimeout> | undefined;

  const store = createStore<AuthState>()((set) => {
    const scheduleExpiry = (expiresAt: number) => {
      clearTimeout(expiryTimer);
      // setTimeout's maximum delay is ~24.8 days; tokens last hours, so this is fine.
      expiryTimer = setTimeout(() => store.getState().signOut(), Math.max(expiresAt - now(), 0));
    };

    const saved = storage.load();
    const valid = saved && saved.expiresAt > now() ? saved : null;
    if (saved && !valid) storage.clear();
    if (valid) scheduleExpiry(valid.expiresAt);

    return {
      token: valid?.token ?? null,
      expiresAt: valid?.expiresAt ?? null,
      user: null,
      signIn: (auth) => {
        const expiresAt = now() + auth.expiresIn * 1000;
        storage.save({ token: auth.accessToken, expiresAt });
        scheduleExpiry(expiresAt);
        set({ token: auth.accessToken, expiresAt, user: auth.user });
      },
      signOut: () => {
        clearTimeout(expiryTimer);
        storage.clear();
        set({ token: null, expiresAt: null, user: null });
      },
    };
  });

  return store;
}

export type AuthStore = ReturnType<typeof createAuthStore>;
