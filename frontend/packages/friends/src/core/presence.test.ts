import { describe, expect, it } from 'vitest';
import { byPresence, isOnline, presenceText, timeAgo } from './presence.ts';
import type { Friend } from './types.ts';

const NOW = Date.parse('2026-12-16T12:00:00Z');
const friend = (username: string, p: Partial<Friend> = {}): Friend => ({
  username,
  avatar: null,
  since: '2026-12-01T00:00:00Z',
  online: false,
  lastSeenAt: null,
  activity: null,
  ...p,
});

describe('presence', () => {
  it('counts a busy friend as online', () => {
    expect(isOnline(friend('a', { activity: { kind: 'X', placeId: null, placeName: null } }))).toBe(
      true,
    );
    expect(isOnline(friend('a', { online: true }))).toBe(true);
    expect(isOnline(friend('a'))).toBe(false);
  });

  it("uses the app's words for what a friend is doing", () => {
    const busy = friend('a', { activity: { kind: 'MEETING', placeId: 3, placeName: 'Room 3' } });
    expect(presenceText(busy, undefined, NOW)).toBe('At Room 3');
    expect(presenceText(busy, (a) => `In a ${a.kind.toLowerCase()}`, NOW)).toBe('In a meeting');
    expect(
      presenceText(friend('a', { activity: { kind: 'X', placeId: null, placeName: null } })),
    ).toBe('Busy');
  });

  it('says online, last seen or offline', () => {
    expect(presenceText(friend('a', { online: true }), undefined, NOW)).toBe('Online');
    expect(presenceText(friend('a', { lastSeenAt: '2026-12-16T09:00:00Z' }), undefined, NOW)).toBe(
      'Last seen 3 h ago',
    );
    expect(presenceText(friend('a'), undefined, NOW)).toBe('Offline');
  });

  it('says how long ago', () => {
    expect(timeAgo('2026-12-16T11:59:40Z', NOW)).toBe('just now');
    expect(timeAgo('2026-12-16T11:55:00Z', NOW)).toBe('5 min ago');
    expect(timeAgo('2026-12-15T11:00:00Z', NOW)).toBe('1 day ago');
    expect(timeAgo('2026-12-12T11:00:00Z', NOW)).toBe('4 days ago');
  });

  it('sorts busy, then online, then the most recently seen', () => {
    const list = [
      friend('zed', { lastSeenAt: '2026-12-10T00:00:00Z' }),
      friend('amy', { lastSeenAt: '2026-12-15T00:00:00Z' }),
      friend('bob', { online: true }),
      friend('cat', { activity: { kind: 'X', placeId: null, placeName: null } }),
      friend('abe', { online: true }),
    ].sort(byPresence);
    expect(list.map((f) => f.username)).toEqual(['cat', 'abe', 'bob', 'amy', 'zed']);
  });
});
