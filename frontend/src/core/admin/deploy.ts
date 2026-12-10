// Words for Admin › Deploy (no React).
import type { DeployResponse, DeployReleaseResponse } from '../api/types';

/** "4 min 52 s", "45 s", "1 h 3 min": how long a deploy took. */
export function duration(from: string, to: string): string {
  const s = Math.max(0, Math.round((Date.parse(to) - Date.parse(from)) / 1000));
  if (s < 60) return `${s} s`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m} min ${s % 60} s`;
  return `${Math.floor(m / 60)} h ${m % 60} min`;
}

/** Who asked for it: the admin, or the command line on the server. */
export function deployBy(d: DeployResponse): string {
  return d.requestedBy ?? 'Command line';
}

/** "1 change" / "3 changes" since the live version. */
export function changesLine(n: number): string {
  return n === 1 ? '1 change since the live version' : `${n} changes since the live version`;
}

/** Whether a release changes the database (a deploy of an older version can't undo it). */
export function changesDatabase(r: DeployReleaseResponse): boolean {
  return r.changes.some((c) => c.migration);
}

/** The step a failed deploy stopped at, by name, if known. */
export function stepName(steps: string[], step: number | null): string | null {
  return step === null ? null : (steps[step - 1] ?? null);
}
