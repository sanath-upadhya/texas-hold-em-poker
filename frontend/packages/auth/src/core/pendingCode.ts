import type { CodeSent } from './types.ts';

/**
 * A sign-up or reset waiting for its emailed code. Times are absolute (ms) on this device's clock,
 * worked out from the server's seconds.
 */
export interface PendingCode {
  id: string;
  email: string;
  expiresAt: number;
  resendAt: number;
}

export function pendingFrom(sent: CodeSent, now: number = Date.now()): PendingCode {
  return {
    id: sent.id,
    email: sent.email,
    expiresAt: now + sent.expiresInSeconds * 1000,
    resendAt: now + sent.resendInSeconds * 1000,
  };
}

export interface PendingCodeStore {
  save(pending: PendingCode): void;
  load(): PendingCode | null;
  clear(): void;
}

/**
 * Keeps one pending code in sessionStorage under `key` (this tab only), so the code page survives
 * a reload.
 */
export function pendingCodeStore(key: string): PendingCodeStore {
  return {
    save(pending) {
      try {
        sessionStorage.setItem(key, JSON.stringify(pending));
      } catch {
        // Storage unavailable: the page still works until reloaded.
      }
    },
    load() {
      try {
        const raw = sessionStorage.getItem(key);
        if (!raw) return null;
        const p = JSON.parse(raw) as Partial<PendingCode>;
        if (
          typeof p.id !== 'string' ||
          typeof p.email !== 'string' ||
          typeof p.expiresAt !== 'number' ||
          typeof p.resendAt !== 'number'
        ) {
          return null;
        }
        return { id: p.id, email: p.email, expiresAt: p.expiresAt, resendAt: p.resendAt };
      } catch {
        return null;
      }
    },
    clear() {
      try {
        sessionStorage.removeItem(key);
      } catch {
        // ignore
      }
    },
  };
}
