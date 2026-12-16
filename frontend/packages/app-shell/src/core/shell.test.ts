import { describe, expect, it } from 'vitest';
import { countLabel, tabTourName } from './shell.ts';

describe('shell helpers', () => {
  it('counts in words', () => {
    expect(countLabel(1, 'invite', 'invites')).toBe('1 invite');
    expect(countLabel(3, 'invite', 'invites')).toBe('3 invites');
  });

  it('names tabs for tours', () => {
    expect(tabTourName('/lobby')).toBe('tab-lobby');
    expect(tabTourName('/admin/users')).toBe('tab-admin-users');
  });
});
