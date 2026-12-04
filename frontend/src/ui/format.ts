const chips = new Intl.NumberFormat('en-US');

export function formatChips(amount: number): string {
  return chips.format(amount);
}

const longDate = new Intl.DateTimeFormat('en-US', { dateStyle: 'long' });

/** `2026-11-02T10:00:00Z` → `November 2, 2026` (in the viewer's time zone). */
export function formatDate(iso: string): string {
  return longDate.format(new Date(iso));
}
