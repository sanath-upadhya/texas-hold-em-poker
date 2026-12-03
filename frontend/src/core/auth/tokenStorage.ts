/** A stored login session. `expiresAt` is a Unix time in milliseconds. */
export interface StoredSession {
  token: string;
  expiresAt: number;
}

/**
 * Where the session is kept. The web uses localStorage; a mobile (Capacitor) build would swap in
 * an implementation backed by the iOS Keychain / Android Keystore.
 */
export interface TokenStorage {
  load(): StoredSession | null;
  save(session: StoredSession): void;
  clear(): void;
}

const KEY = 'holdem.session';

export const browserTokenStorage: TokenStorage = {
  load() {
    try {
      const raw = localStorage.getItem(KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw) as Partial<StoredSession>;
      if (typeof parsed.token !== 'string' || typeof parsed.expiresAt !== 'number') return null;
      return { token: parsed.token, expiresAt: parsed.expiresAt };
    } catch {
      return null; // storage unavailable (private mode) or corrupt
    }
  },
  save(session) {
    try {
      localStorage.setItem(KEY, JSON.stringify(session));
    } catch {
      // Storage unavailable: the session still lives in memory until the tab closes.
    }
  },
  clear() {
    try {
      localStorage.removeItem(KEY);
    } catch {
      // ignore
    }
  },
};

export function memoryTokenStorage(initial: StoredSession | null = null): TokenStorage {
  let session = initial;
  return {
    load: () => session,
    save: (s) => {
      session = s;
    },
    clear: () => {
      session = null;
    },
  };
}
