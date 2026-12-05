import type { LeaderboardPeriod } from '../api/types';

// Words for the leaderboard screen. No React, so the mobile app can reuse it.

export const PERIODS: { id: LeaderboardPeriod; label: string; phrase: string }[] = [
  { id: 'WEEK', label: 'This week', phrase: 'this week' },
  { id: 'MONTH', label: 'This month', phrase: 'this month' },
  { id: 'ALL', label: 'All time', phrase: 'of all time' },
];

/** The period named in the URL (`?period=month`), else this week. */
export function periodFromParam(value: string | null): LeaderboardPeriod {
  return PERIODS.find((p) => p.id === value?.toUpperCase())?.id ?? 'WEEK';
}

export function periodPhrase(period: LeaderboardPeriod): string {
  return PERIODS.find((p) => p.id === period)?.phrase ?? '';
}

const RESET_FORMAT: Intl.DateTimeFormatOptions = {
  weekday: 'long',
  month: 'short',
  day: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
};

/** "Starts over Monday, Dec 7, 12:00 AM" in the viewer's time zone, or the all-time note. */
export function resetText(endsAt: string | null | undefined, timeZone?: string): string {
  if (!endsAt) return 'Every hand since the tables opened';
  const format = new Intl.DateTimeFormat('en-US', { ...RESET_FORMAT, timeZone });
  return `Starts over ${format.format(new Date(endsAt))}`;
}
