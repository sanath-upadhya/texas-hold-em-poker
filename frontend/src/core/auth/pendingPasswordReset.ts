import type { PasswordResetResponse } from '../api/types';

/**
 * The "forgot password" request waiting for its emailed code, kept in sessionStorage (this tab
 * only) so the reset page survives a reload. Times are absolute (ms) on this device's clock.
 */
export interface PendingPasswordReset {
  resetId: string;
  email: string;
  expiresAt: number;
  resendAt: number;
}

const KEY = 'holdem.pendingPasswordReset';

export function fromResetResponse(
  response: PasswordResetResponse,
  now: number = Date.now(),
): PendingPasswordReset {
  return {
    resetId: response.resetId,
    email: response.email,
    expiresAt: now + response.expiresInSeconds * 1000,
    resendAt: now + response.resendInSeconds * 1000,
  };
}

export function savePendingPasswordReset(pending: PendingPasswordReset): void {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(pending));
  } catch {
    // Storage unavailable: the page still works until reloaded.
  }
}

export function loadPendingPasswordReset(): PendingPasswordReset | null {
  try {
    const raw = sessionStorage.getItem(KEY);
    if (!raw) return null;
    const p = JSON.parse(raw) as Partial<PendingPasswordReset>;
    if (
      typeof p.resetId !== 'string' ||
      typeof p.email !== 'string' ||
      typeof p.expiresAt !== 'number' ||
      typeof p.resendAt !== 'number'
    ) {
      return null;
    }
    return p as PendingPasswordReset;
  } catch {
    return null;
  }
}

export function clearPendingPasswordReset(): void {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // ignore
  }
}
