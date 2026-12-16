import { beforeEach, describe, expect, it } from 'vitest';
import { pendingCodeStore, pendingFrom } from './pendingCode.ts';

describe('pending codes', () => {
  beforeEach(() => sessionStorage.clear());

  it('turns the seconds into times on this clock', () => {
    expect(
      pendingFrom(
        { id: 'r1', email: 'a•••@x.io', expiresInSeconds: 600, resendInSeconds: 60 },
        1000,
      ),
    ).toEqual({ id: 'r1', email: 'a•••@x.io', expiresAt: 601_000, resendAt: 61_000 });
  });

  it('keeps one per key in sessionStorage', () => {
    const store = pendingCodeStore('app.pendingRegistration');
    expect(store.load()).toBeNull();
    store.save({ id: 'r1', email: 'a•••@x.io', expiresAt: 2, resendAt: 1 });
    expect(pendingCodeStore('app.pendingRegistration').load()?.id).toBe('r1');
    expect(pendingCodeStore('app.pendingPasswordReset').load()).toBeNull();
    store.clear();
    expect(store.load()).toBeNull();
  });

  it('ignores something else stored under the key', () => {
    sessionStorage.setItem('k', JSON.stringify({ registrationId: 'r1' }));
    expect(pendingCodeStore('k').load()).toBeNull();
  });
});
