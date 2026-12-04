import { beforeEach, describe, expect, it } from 'vitest';
import { setSignOutNotice, takeSignOutNotice } from './signOutNotice';

describe('signOutNotice', () => {
  beforeEach(() => sessionStorage.clear());

  it('is returned once', () => {
    setSignOutNotice('accountDeleted');
    expect(takeSignOutNotice()).toBe('accountDeleted');
    expect(takeSignOutNotice()).toBeNull();
  });

  it('ignores unknown values', () => {
    sessionStorage.setItem('holdem.signOutNotice', 'something-else');
    expect(takeSignOutNotice()).toBeNull();
  });
});
