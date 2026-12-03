import type { PendingRegistrationResponse } from '../api/types';

/**
 * The registration waiting for its emailed code, kept in sessionStorage (this tab only) so the
 * verify page survives a reload. Times are absolute (ms) on this device's clock, computed from
 * the server's relative seconds.
 */
export interface PendingRegistration {
  registrationId: string;
  email: string;
  expiresAt: number;
  resendAt: number;
}

const KEY = 'holdem.pendingRegistration';

export function fromResponse(
  response: PendingRegistrationResponse,
  now: number = Date.now(),
): PendingRegistration {
  return {
    registrationId: response.registrationId,
    email: response.email,
    expiresAt: now + response.expiresInSeconds * 1000,
    resendAt: now + response.resendInSeconds * 1000,
  };
}

export function savePendingRegistration(pending: PendingRegistration): void {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(pending));
  } catch {
    // Storage unavailable: the page still works until reloaded.
  }
}

export function loadPendingRegistration(): PendingRegistration | null {
  try {
    const raw = sessionStorage.getItem(KEY);
    if (!raw) return null;
    const p = JSON.parse(raw) as Partial<PendingRegistration>;
    if (
      typeof p.registrationId !== 'string' ||
      typeof p.email !== 'string' ||
      typeof p.expiresAt !== 'number' ||
      typeof p.resendAt !== 'number'
    ) {
      return null;
    }
    return p as PendingRegistration;
  } catch {
    return null;
  }
}

export function clearPendingRegistration(): void {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // ignore
  }
}
