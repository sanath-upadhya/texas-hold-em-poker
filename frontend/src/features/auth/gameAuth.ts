import type { AuthApi, AuthConfig } from '@sanath-upadhya/auth';
import type { UserResponse } from '../../core/api/types';
import type { AuthStore } from '../../core/auth/authStore';
import { AuthLayout } from './AuthLayout';

const paths = { home: '/lobby' };
const words = {
  registerIntro:
    "We'll email you a code to confirm your address. You'll get 50,000 play chips to start.",
};

/** The game's settings for `@sanath-upadhya/auth`: the felt layout, the lobby, its words and keys. */
export function gameAuthConfig(
  api: AuthApi<UserResponse>,
  store: AuthStore,
): AuthConfig<UserResponse> {
  return { api, store, Layout: AuthLayout, paths, words, storagePrefix: 'holdem' };
}
