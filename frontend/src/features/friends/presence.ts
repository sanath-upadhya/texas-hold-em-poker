import type { FriendResponse } from '../../core/api/types';
import { sentAgo } from '../private/format';

export type Presence = Pick<FriendResponse, 'online' | 'lastSeenAt' | 'activity'>;

/** Online now: using the app, or playing somewhere. */
export const isOnline = (p: Presence) => p.online || p.activity != null;

/** "Playing at Main Street 1", "At a private table", "Practicing", "Online" or "Last seen 3 h ago". */
export function presenceText(p: Presence, now: number = Date.now()): string {
  if (p.activity?.kind === 'PUBLIC') return `Playing at ${p.activity.placeName}`;
  if (p.activity?.kind === 'PRIVATE') return 'At a private table';
  if (p.activity?.kind === 'PRACTICE') return 'Practicing';
  if (p.online) return 'Online';
  return p.lastSeenAt ? `Last seen ${sentAgo(p.lastSeenAt, now)}` : 'Offline';
}

/** Playing first, then online (each A to Z), then offline friends, the most recently seen first. */
export function byPresence<T extends Presence & { username: string }>(a: T, b: T): number {
  const rank = (p: Presence) => (p.activity ? 0 : p.online ? 1 : 2);
  const lastSeen = rank(a) === 2 ? (b.lastSeenAt ?? '').localeCompare(a.lastSeenAt ?? '') : 0;
  return rank(a) - rank(b) || lastSeen || a.username.localeCompare(b.username);
}
