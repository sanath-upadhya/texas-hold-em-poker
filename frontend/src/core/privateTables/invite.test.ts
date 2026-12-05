import { beforeEach, describe, expect, it } from 'vitest';
import {
  hasPendingInvite,
  inviteLink,
  inviteMessage,
  isInviteCode,
  normalizeInviteCode,
  savePendingInvite,
  takePendingInvite,
} from './invite';

describe('invite codes', () => {
  beforeEach(() => sessionStorage.clear());

  it('tidies typed codes and pulls the code out of a pasted link', () => {
    expect(normalizeInviteCode(' k7q-m42 ')).toBe('K7QM42');
    expect(normalizeInviteCode('https://holdem.example/join/K7QM42')).toBe('K7QM42');
    expect(
      normalizeInviteCode('Join my table: https://holdem.example/join/k7qm42 (code K7QM42)'),
    ).toBe('K7QM42');
  });

  it('knows a whole code', () => {
    expect(isInviteCode('K7QM42')).toBe(true);
    expect(isInviteCode('K7QM4')).toBe(false);
    expect(isInviteCode('K7QM42X')).toBe(false);
  });

  it('builds the link and the message', () => {
    const link = inviteLink('https://holdem.example', 'K7QM42');
    expect(link).toBe('https://holdem.example/join/K7QM42');
    expect(inviteMessage('Friday night', link, 'K7QM42')).toBe(
      'Join my poker table "Friday night" on Hold\'em: https://holdem.example/join/K7QM42 (code K7QM42)',
    );
  });

  it('remembers an invite until it is taken', () => {
    expect(takePendingInvite()).toBeNull();
    savePendingInvite('K7QM42');
    expect(hasPendingInvite()).toBe(true);
    expect(takePendingInvite()).toBe('K7QM42');
    expect(takePendingInvite()).toBeNull();
  });
});
