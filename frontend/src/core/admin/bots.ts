import type {
  BotBrain,
  BotChangeResponse,
  BotDifficultyResponse,
  BotVersionResponse,
} from '../api/types';

// Words for the admin console's Bots tab. No React, so the mobile app can reuse it.

export const BRAIN_NAMES: Record<BotBrain, string> = {
  RULES: 'Rules',
  TUNED: 'Tuned',
  MODEL: 'Model',
};

export const BRAIN_NOTES: Record<BotBrain, string> = {
  RULES: 'The numbers the bots shipped with. Never changes on its own.',
  TUNED: 'The same play, with its numbers adjusted each night from practice hands against people.',
  MODEL: 'A strategy learned by playing millions of hands. Falls back to Tuned if it can’t answer.',
};

export const BRAINS: BotBrain[] = ['RULES', 'TUNED', 'MODEL'];

const oneDecimal = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
});
const count = new Intl.NumberFormat('en-US');

/** `+3.1`, `−2.0` (a real minus sign). */
export function signedBb(value: number): string {
  return `${value < 0 ? '−' : '+'}${oneDecimal.format(Math.abs(value))}`;
}

/** "1,904 hands against people this week" and who wins, or that there were none. */
export function weekLine(d: BotDifficultyResponse): { hands: string; result: string | null } {
  if (d.handsThisWeek === 0 || d.peopleBbPer100 === null) {
    return { hands: 'No hands against people this week', result: null };
  }
  const hands = `${count.format(d.handsThisWeek)} hand${d.handsThisWeek === 1 ? '' : 's'} against people this week`;
  const result =
    d.peopleBbPer100 > 0
      ? `People win ${signedBb(d.peopleBbPer100)} bb/100`
      : `Bots win ${signedBb(-d.peopleBbPer100)} bb/100`;
  return { hands, result };
}

/** Under a difficulty's switch: what its brain plays now. */
export function brainStatus(d: BotDifficultyResponse): string {
  if (d.brain === 'RULES') return 'Rules as shipped';
  if (d.brain === 'MODEL') return 'Model';
  return d.tunedVersion === 0
    ? 'Not tuned yet: plays the Rules numbers'
    : `Tuned v${d.tunedVersion}`;
}

/** 0.088 → "0.088", 50 → "50". */
function number(value: number): string {
  return String(Number(value.toFixed(3)));
}

/** "Bluffs when checked to, heads-up: 0.08 → 0.088". */
export function changeText(c: BotChangeResponse): string {
  return `${c.description}: ${number(c.from)} → ${number(c.to)}`;
}

/** Where a version came from: "Nightly tuning · 3,412 hands", "Rolled back to v10 by sanath", ... */
export function versionSource(v: BotVersionResponse): string {
  switch (v.source) {
    case 'TUNING':
      return `Nightly tuning · ${count.format(v.handsUsed)} hands`;
    case 'ROLLBACK':
      return `Rolled back to v${v.rolledBackTo ?? '?'}'s numbers by ${v.createdBy ?? 'an admin'}`;
    default:
      return 'The numbers the bots shipped with (Rules)';
  }
}

/** "Changed", "No change", "Skipped" or "Failed" for a nightly run's outcome. */
export function outcomeName(outcome: string): string {
  switch (outcome) {
    case 'CHANGED':
      return 'Changed';
    case 'SKIPPED':
      return 'Skipped';
    case 'FAILED':
      return 'Failed';
    default:
      return 'No change';
  }
}
