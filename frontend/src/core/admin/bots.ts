import type {
  BotBrain,
  BotChangeResponse,
  BotDifficultyResponse,
  BotModelServerResponse,
  BotsOverviewResponse,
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
  MODEL:
    'A strategy learned by playing millions of hands. Falls back to Tuned if it can’t answer. Medium and Easy play it with deliberate mistakes.',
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

/** Running servers that don't have the newest model loaded (none while there's no model). */
export function serversWithoutModel(data: BotsOverviewResponse): BotModelServerResponse[] {
  const model = data.model;
  if (!model) return [];
  return data.modelServers.filter((s) => s.modelVersion !== model.version);
}

/** "backend-2", "backend-2 and backend-3", "backend-1, backend-2 and backend-3". */
export function listNames(names: string[]): string {
  if (names.length <= 1) return names.join('');
  return `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
}

/** Where the newest model is loaded: "backend-1, backend-2", or "backend-1 only" if not everywhere. */
export function loadedOn(data: BotsOverviewResponse): string {
  const model = data.model;
  if (!model) return 'Nowhere';
  const on = data.modelServers.filter((s) => s.modelVersion === model.version).map((s) => s.node);
  return serversWithoutModel(data).length === 0 ? on.join(', ') : `${on.join(', ')} only`;
}

/** "Model v3 · trained Dec 2 · 6.1 million self-play hands". */
export function modelTitle(model: NonNullable<BotsOverviewResponse['model']>): string {
  const parts = [`Model v${model.version}`];
  parts.push(
    `trained ${new Date(model.publishedAt).toLocaleDateString('en-US', { month: 'short', day: 'numeric' })}`,
  );
  if (model.selfPlayHands !== null)
    parts.push(`${handsInWords(model.selfPlayHands)} self-play hands`);
  return parts.join(' · ');
}

/** 6_100_000 → "6.1 million", 850_000 → "850,000". */
export function handsInWords(hands: number): string {
  if (hands >= 1_000_000) {
    return `${Number((hands / 1_000_000).toFixed(1))} million`;
  }
  return count.format(hands);
}

/** "1,284 moves", "1 move". */
export function movesText(n: number): string {
  return `${count.format(n)} move${n === 1 ? '' : 's'}`;
}

/** Under a difficulty's switch: what its brain plays now. */
export function brainStatus(d: BotDifficultyResponse, data?: BotsOverviewResponse): string {
  if (d.brain === 'RULES') return 'Rules as shipped';
  if (d.brain === 'MODEL') {
    if (!data?.model) return 'No model loaded: plays Tuned';
    const missing = serversWithoutModel(data).map((s) => s.node);
    return missing.length === 0
      ? `Model v${data.model.version}`
      : `Model v${data.model.version} · using Tuned on ${listNames(missing)}`;
  }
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
