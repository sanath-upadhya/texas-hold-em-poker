/** A stored session. `expiresAt` is a Unix time in milliseconds. */
export interface StoredSession {
  token: string;
  expiresAt: number;
}

/**
 * Where the session is kept. The web uses localStorage; a mobile (Capacitor) build can swap in
 * one backed by the iOS Keychain / Android Keystore.
 */
export interface TokenStorage {
  load(): StoredSession | null;
  save(session: StoredSession): void;
  clear(): void;
}

/** The session in localStorage under `key`. */
export function browserTokenStorage(key = 'auth.session'): TokenStorage {
  return {
    load() {
      try {
        const raw = localStorage.getItem(key);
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
        localStorage.setItem(key, JSON.stringify(session));
      } catch {
        // Storage unavailable: the session still lives in memory until the tab closes.
      }
    },
    clear() {
      try {
        localStorage.removeItem(key);
      } catch {
        // ignore
      }
    },
  };
}

/** A session kept in memory only (tests, or a build without storage). */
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
