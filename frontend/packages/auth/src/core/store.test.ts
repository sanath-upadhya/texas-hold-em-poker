import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createAuthStore } from './store.ts';
import { memoryTokenStorage } from './tokenStorage.ts';

const alice = { id: 'a1', username: 'alice' };

function authResponse(user = alice) {
  return { accessToken: 'token-123', expiresIn: 14_400, user };
}

describe('createAuthStore', () => {
  beforeEach(() => vi.useFakeTimers({ now: 1_000_000 }));
  afterEach(() => vi.useRealTimers());

  it('signIn stores the token with its expiry and the user', () => {
    const storage = memoryTokenStorage();
    const store = createAuthStore(storage);

    store.getState().signIn(authResponse());

    expect(store.getState().token).toBe('token-123');
    expect(store.getState().user).toEqual(alice);
    expect(storage.load()).toEqual({ token: 'token-123', expiresAt: 1_000_000 + 14_400_000 });
  });

  it('restores a saved session that has not expired', () => {
    const store = createAuthStore(memoryTokenStorage({ token: 'saved', expiresAt: 2_000_000 }));
    expect(store.getState().token).toBe('saved');
  });

  it('discards a saved session that has expired', () => {
    const storage = memoryTokenStorage({ token: 'old', expiresAt: 999_999 });
    const store = createAuthStore(storage);
    expect(store.getState().token).toBeNull();
    expect(storage.load()).toBeNull();
  });

  it('signs out automatically when the token expires', () => {
    const store = createAuthStore(memoryTokenStorage());
    store.getState().signIn(authResponse());

    vi.advanceTimersByTime(14_400_000 - 1);
    expect(store.getState().token).toBe('token-123');
    vi.advanceTimersByTime(1);
    expect(store.getState().token).toBeNull();
  });

  it('signOut clears everything', () => {
    const storage = memoryTokenStorage();
    const store = createAuthStore(storage);
    store.getState().signIn(authResponse());
    store.getState().signOut();
    expect(store.getState()).toMatchObject({ token: null, expiresAt: null, user: null });
    expect(storage.load()).toBeNull();
  });
});
