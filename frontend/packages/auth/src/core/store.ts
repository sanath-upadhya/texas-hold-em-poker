import { createStore } from 'zustand/vanilla';
import type { TokenStorage } from './tokenStorage.ts';
import type { SignedIn } from './types.ts';

export interface AuthState<U> {
  token: string | null;
  expiresAt: number | null;
  /** The user from the last sign-in (not restored from storage: fetch it again if you need it). */
  user: U | null;
  signIn: (signedIn: SignedIn<U>) => void;
  signOut: () => void;
}

/**
 * The session, independent of React. Restores a saved one on creation (unless it has expired) and
 * signs out by itself when the token expires.
 */
export function createAuthStore<U>(storage: TokenStorage, now: () => number = Date.now) {
  let expiryTimer: ReturnType<typeof setTimeout> | undefined;

  const store = createStore<AuthState<U>>()((set) => {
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
      signIn: (signedIn) => {
        const expiresAt = now() + signedIn.expiresIn * 1000;
        storage.save({ token: signedIn.accessToken, expiresAt });
        scheduleExpiry(expiresAt);
        set({ token: signedIn.accessToken, expiresAt, user: signedIn.user });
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

export type AuthStore<U> = ReturnType<typeof createAuthStore<U>>;
