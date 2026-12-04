const time = new Intl.DateTimeFormat('en-US', { hour: 'numeric', minute: '2-digit' });
const dayAndTime = new Intl.DateTimeFormat('en-US', {
  weekday: 'short',
  hour: 'numeric',
  minute: '2-digit',
});

/** "3:40 PM" today, "tomorrow at 3:40 PM", else "Sat 3:40 PM" (in the viewer's time zone). */
export function formatWhen(iso: string, now: number): string {
  const at = new Date(iso);
  const today = new Date(now);
  const tomorrow = new Date(now);
  tomorrow.setDate(today.getDate() + 1);
  if (at.toDateString() === today.toDateString()) return `today at ${time.format(at)}`;
  if (at.toDateString() === tomorrow.toDateString()) return `tomorrow at ${time.format(at)}`;
  return dayAndTime.format(at);
}

/** Time left as "23 h 59 min", "59 min" or "1 min". */
export function formatTimeLeft(ms: number): string {
  const minutes = Math.max(1, Math.ceil(ms / 60_000));
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${m} min`;
  return m === 0 ? `${h} h` : `${h} h ${m} min`;
}
