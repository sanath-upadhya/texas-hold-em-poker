import type { Role } from '../api/types';

// Words and chart maths for the Analytics tab. No React, so the mobile app can reuse it.

export const RANGES = [
  { days: 7, label: '7 days' },
  { days: 30, label: '30 days' },
  { days: 90, label: '90 days' },
] as const;

export type RangeDays = (typeof RANGES)[number]['days'];

/** The range named in the URL (`?days=7`), else 30 days. */
export function rangeFromParam(value: string | null): RangeDays {
  return RANGES.find((r) => String(r.days) === value)?.days ?? 30;
}

/** Analytics staff and admins see the Analytics tab. */
export function isStaff(role: Role | undefined): boolean {
  return role === 'ANALYTICS' || role === 'ADMIN';
}

export function roleLabel(role: Role): string {
  return role === 'ADMIN' ? 'Admin' : role === 'ANALYTICS' ? 'Analytics' : 'Player';
}

/** The viewer's IANA time zone (days on the charts are cut there), else UTC. */
export function browserTimeZone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
  } catch {
    return 'UTC';
  }
}

const DAY = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', timeZone: 'UTC' });

/** `2026-12-05` → `Dec 5`. The date is already the viewer's day, so no time zone shift. */
export function dayLabel(date: string): string {
  return DAY.format(new Date(`${date}T00:00:00Z`));
}

/**
 * The top of a chart's axis: the smallest "round" number (1, 2, 3, 4, 5, 6, 8 × a power of ten)
 * at or above `max`, so the half-way line is a whole number too where it can be.
 */
export function axisMax(max: number): number {
  if (max <= 0) return 4;
  const power = 10 ** Math.floor(Math.log10(max));
  const step = [1, 2, 3, 4, 5, 6, 8, 10].find((m) => m * power >= max) ?? 10;
  return step * power < 4 ? 4 : step * power;
}

/** Label every `n`th day so about `fit` labels show. */
export function labelEvery(days: number, fit: number): number {
  return Math.max(1, Math.ceil(days / Math.max(2, fit)));
}
