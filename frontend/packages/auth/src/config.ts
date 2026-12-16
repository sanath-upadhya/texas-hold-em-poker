import { createContext, useContext, type ComponentType, type ReactNode } from 'react';
import type { AuthApi } from './core/api.ts';
import type { PendingCodeStore } from './core/pendingCode.ts';
import type { AuthStore } from './core/store.ts';

/** Where the screens live and where signing in goes. */
export interface AuthPaths {
  /** Where people land after signing in (default `/`). */
  home: string;
  login: string;
  register: string;
  /** Sign-up step 2, the emailed code. */
  verify: string;
  forgotPassword: string;
  /** Forgot password step 2, the code and a new password. */
  resetPassword: string;
}

export const DEFAULT_PATHS: AuthPaths = {
  home: '/',
  login: '/login',
  register: '/register',
  verify: '/register/verify',
  forgotPassword: '/forgot-password',
  resetPassword: '/forgot-password/reset',
};

/** The words that depend on your app. */
export interface AuthWords {
  /** Under "Sign in". */
  loginIntro: string;
  /** Under "Create your account". */
  registerIntro: string;
}

/** What the sign-in screens need from the app. */
export interface AuthConfig<U = unknown> {
  api: AuthApi<U>;
  store: AuthStore<U>;
  /** Wraps every screen (your logo, art, ...); default: the form centred on the page. */
  Layout?: ComponentType<{ children: ReactNode }>;
  paths?: Partial<AuthPaths>;
  words?: Partial<AuthWords>;
  /** sessionStorage keys of the pending sign-up and reset are `<prefix>.pendingRegistration` and `<prefix>.pendingPasswordReset` (default `auth`). */
  storagePrefix?: string;
}

export interface ResolvedConfig {
  api: AuthApi<unknown>;
  store: AuthStore<unknown>;
  Layout: ComponentType<{ children: ReactNode }>;
  paths: AuthPaths;
  words: AuthWords;
  pendingRegistration: PendingCodeStore;
  pendingReset: PendingCodeStore;
}

export const AuthContext = createContext<ResolvedConfig | null>(null);

export function useAuthConfig(): ResolvedConfig {
  const config = useContext(AuthContext);
  if (!config) throw new Error('Sign-in screens must be inside <AuthProvider>');
  return config;
}
