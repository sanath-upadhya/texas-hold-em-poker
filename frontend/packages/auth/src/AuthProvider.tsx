import { useMemo, type ReactNode } from 'react';
import { AuthContext, DEFAULT_PATHS, type AuthConfig, type ResolvedConfig } from './config.ts';
import { pendingCodeStore } from './core/pendingCode.ts';

function CenteredLayout({ children }: { children: ReactNode }) {
  return (
    <main className="flex flex-1 items-start justify-center px-6 py-8 md:items-center">
      <div className="w-full max-w-[380px]">{children}</div>
    </main>
  );
}

/**
 * Gives the sign-in screens your API, session store, layout and words. Put it inside your
 * QueryClientProvider and router.
 */
export function AuthProvider<U>({
  config,
  children,
}: {
  config: AuthConfig<U>;
  children: ReactNode;
}) {
  const { api, store, Layout, paths, words, storagePrefix = 'auth' } = config;
  const value = useMemo<ResolvedConfig>(
    () => ({
      api: api as ResolvedConfig['api'],
      store: store as unknown as ResolvedConfig['store'],
      Layout: Layout ?? CenteredLayout,
      paths: { ...DEFAULT_PATHS, ...paths },
      words: {
        loginIntro: 'Welcome back. Use your username or email.',
        registerIntro: "We'll email you a code to confirm your address.",
        ...words,
      },
      pendingRegistration: pendingCodeStore(`${storagePrefix}.pendingRegistration`),
      pendingReset: pendingCodeStore(`${storagePrefix}.pendingPasswordReset`),
    }),
    [api, store, Layout, paths, words, storagePrefix],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
