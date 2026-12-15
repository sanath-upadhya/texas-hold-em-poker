const chips = new Intl.NumberFormat('en-US');

export function formatChips(amount: number): string {
  return chips.format(amount);
}

const longDate = new Intl.DateTimeFormat('en-US', { dateStyle: 'long' });

/** `2026-11-02T10:00:00Z` → `November 2, 2026` (in the viewer's time zone). */
export function formatDate(iso: string): string {
  return longDate.format(new Date(iso));
}

/** 125 seconds becomes "2:05". */
export function formatCountdown(ms: number): string {
  const total = Math.max(0, Math.ceil(ms / 1000));
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`;
}
