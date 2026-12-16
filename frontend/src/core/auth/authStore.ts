import {
  browserTokenStorage as packageBrowserStorage,
  createAuthStore as createPackageStore,
  type AuthState as PackageAuthState,
  type AuthStore as PackageAuthStore,
  type TokenStorage,
} from '@sanath-upadhya/auth/core';
import type { UserResponse } from '../api/types';

export {
  memoryTokenStorage,
  type StoredSession,
  type TokenStorage,
} from '@sanath-upadhya/auth/core';

/** The game's session (`@sanath-upadhya/auth`) with its full user. */
export type AuthState = PackageAuthState<UserResponse>;
export type AuthStore = PackageAuthStore<UserResponse>;

/** The session in localStorage under the game's key. */
export const browserTokenStorage = packageBrowserStorage('holdem.session');

export function createAuthStore(storage: TokenStorage, now: () => number = Date.now): AuthStore {
  return createPackageStore<UserResponse>(storage, now);
}
