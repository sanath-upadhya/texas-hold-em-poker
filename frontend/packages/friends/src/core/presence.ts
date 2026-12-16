import type { FriendActivity, Presence } from './types.ts';

/** Words for what a friend is doing; the app supplies its own for its kinds. */
export type DescribeActivity = (activity: FriendActivity) => string;

/** Without the app's words: "At <place>", else "Busy". */
export const defaultDescribeActivity: DescribeActivity = (a) =>
  a.placeName ? `At ${a.placeName}` : 'Busy';

/** Online now: using the app, or doing something. */
export const isOnline = (p: Presence) => p.online || p.activity != null;

/** "just now", "5 min ago", "3 h ago", "1 day ago", "4 days ago". */
export function timeAgo(at: string, now: number = Date.now()): string {
  const minutes = Math.max(0, Math.floor((now - Date.parse(at)) / 60_000));
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h ago`;
  const days = Math.floor(hours / 24);
  return days === 1 ? '1 day ago' : `${days} days ago`;
}

/** What they're doing, "Online", "Last seen 3 h ago" or "Offline". */
export function presenceText(
  p: Presence,
  describe: DescribeActivity = defaultDescribeActivity,
  now: number = Date.now(),
): string {
  if (p.activity) return describe(p.activity);
  if (p.online) return 'Online';
  return p.lastSeenAt ? `Last seen ${timeAgo(p.lastSeenAt, now)}` : 'Offline';
}

/** Busy first, then online (each A to Z), then offline friends, the most recently seen first. */
export function byPresence<T extends Presence & { username: string }>(a: T, b: T): number {
  const rank = (p: Presence) => (p.activity ? 0 : p.online ? 1 : 2);
  const lastSeen = rank(a) === 2 ? (b.lastSeenAt ?? '').localeCompare(a.lastSeenAt ?? '') : 0;
  return rank(a) - rank(b) || lastSeen || a.username.localeCompare(b.username);
}
