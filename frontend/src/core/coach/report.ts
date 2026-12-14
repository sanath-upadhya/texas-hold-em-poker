/**
 * The words of the Coach page: the server sends codes and numbers (metrics, leaks, seats) and
 * these turn them into what the player reads. No React, so the mobile app can reuse it.
 */
import type {
  CoachExampleResponse,
  CoachLeakResponse,
  CoachNumberResponse,
  CoachReportResponse,
  CoachWeekResponse,
} from '../api/types';

export interface MetricInfo {
  /** Plain words: "Hands you play". */
  name: string;
  /** The poker term players may know: "VPIP". */
  term: string;
  unit: '%' | 'x';
  /** Right end of the range bar. */
  max: number;
  explain: string;
}

export const METRICS: Record<string, MetricInfo> = {
  VPIP: {
    name: 'Hands you play',
    term: 'VPIP',
    unit: '%',
    max: 60,
    explain: 'Hands where you put chips in before the flop by choice.',
  },
  PFR: {
    name: 'Hands you raise before the flop',
    term: 'PFR',
    unit: '%',
    max: 60,
    explain: 'Close to "hands you play" means you raise rather than call.',
  },
  THREE_BET: {
    name: 'Re-raises before the flop',
    term: '3-bet',
    unit: '%',
    max: 20,
    explain: 'How often you re-raise when someone has already raised.',
  },
  AGGRESSION: {
    name: 'Aggression after the flop',
    term: 'AF',
    unit: 'x',
    max: 5,
    explain: 'Bets and raises for every call. Under 1.5 means you mostly call.',
  },
  CBET: {
    name: 'Following up a preflop raise',
    term: 'C-bet',
    unit: '%',
    max: 100,
    explain: 'You raised before the flop, then bet the flop.',
  },
  FOLD_TO_CBET: {
    name: 'Giving up when someone follows up',
    term: 'Fold to c-bet',
    unit: '%',
    max: 100,
    explain: 'You fold the flop to the preflop raiser’s bet.',
  },
  WTSD: {
    name: 'Going to showdown',
    term: 'WTSD',
    unit: '%',
    max: 60,
    explain: 'Of the hands where you saw the flop.',
  },
  WSD: {
    name: 'Winning at showdown',
    term: 'W$SD',
    unit: '%',
    max: 100,
    explain: 'Of the showdowns you reached.',
  },
};

const UNKNOWN_METRIC: MetricInfo = { name: '', term: '', unit: '%', max: 100, explain: '' };

export function metricInfo(key: string): MetricInfo {
  return METRICS[key] ?? { ...UNKNOWN_METRIC, name: key };
}

export const SEAT_NAMES: Record<string, string> = {
  EARLY: 'Early',
  MIDDLE: 'Middle',
  LATE: 'Late',
  BLINDS: 'Blinds',
};

/** "38%" or "1.1"; "–" when there's no number yet. */
export function formatValue(value: number | null, unit: '%' | 'x' = '%'): string {
  if (value === null) return '–';
  return unit === '%' ? `${Math.round(value)}%` : value.toFixed(1);
}

/** "20–30%" or "2.0–3.5". */
export function formatRange(n: Pick<CoachNumberResponse, 'low' | 'high'>, unit: '%' | 'x' = '%') {
  return unit === '%'
    ? `${Math.round(n.low)}–${Math.round(n.high)}%`
    : `${n.low.toFixed(1)}–${n.high.toFixed(1)}`;
}

export function inRange(n: CoachNumberResponse): boolean {
  return n.value !== null && n.value >= n.low && n.value <= n.high;
}

/** Off target, counting only numbers with enough hands behind them. */
export function offTarget(n: CoachNumberResponse): boolean {
  return n.enough && n.value !== null && !inRange(n);
}

/** "+8.4", "−6.2", "0.0", or "–" without hands. */
export function formatBb100(v: number | null): string {
  if (v === null) return '–';
  if (v > 0) return `+${v.toFixed(1)}`;
  if (v < 0) return `−${Math.abs(v).toFixed(1)}`;
  return '0.0';
}

const STYLES: Record<string, { label: string; sentence: string }> = {
  TIGHT_AGGRESSIVE: {
    label: 'Tight and aggressive',
    sentence: 'You pick your hands and push them. This is the style most winning players use.',
  },
  LOOSE_AGGRESSIVE: {
    label: 'Loose and aggressive',
    sentence:
      'You play a lot of hands and bet them hard. It can win, but it’s hard to get right: playing a few fewer hands usually helps.',
  },
  TIGHT_PASSIVE: {
    label: 'Tight and passive',
    sentence:
      'You pick good hands but mostly call with them. Raising the hands you play wins more pots.',
  },
  LOOSE_PASSIVE: {
    label: 'Loose and passive',
    sentence:
      'You play a lot of hands and mostly call. Winning players usually play fewer hands and raise the ones they play.',
  },
};

export function styleText(style: string | null): { label: string; sentence: string } | null {
  return style === null ? null : (STYLES[style] ?? null);
}

export interface LeakText {
  title: string;
  /** What the player does now, with their numbers. */
  you: string;
  aim: string;
  tip: string;
}

function num(leak: CoachLeakResponse, key: string): CoachNumberResponse | undefined {
  return leak.numbers.find((n) => n.key === key);
}

function pct(n: CoachNumberResponse | undefined): string {
  return formatValue(n?.value ?? null);
}

function aimRange(n: CoachNumberResponse | undefined, unit: '%' | 'x' = '%'): string {
  return n ? `Aim: ${formatRange(n, unit)}` : '';
}

/** The words for one thing to work on. */
export function leakText(leak: CoachLeakResponse): LeakText {
  switch (leak.code) {
    case 'CALLS_MORE_THAN_RAISES':
      return {
        title: 'You call before the flop far more than you raise',
        you: `You play ${pct(num(leak, 'VPIP'))} of hands but raise only ${pct(num(leak, 'PFR'))}`,
        aim: 'Aim: raise at least two of every three hands you play',
        tip: 'When a hand is good enough to call with, it’s usually good enough to raise. If it isn’t, fold it. Raising wins the blinds right away and makes the pot yours to take later.',
      };
    case 'TOO_MANY_HANDS_EARLY':
      return {
        title: 'You play too many hands from early seats',
        you: `You play ${pct(num(leak, 'EARLY'))} of hands when you act first after the blinds`,
        aim: aimRange(num(leak, 'EARLY')),
        tip: 'Acting first means everyone after you decides with more information. Keep early seats for pairs, two high cards and strong aces.',
      };
    case 'TOO_MANY_HANDS':
      return {
        title: 'You play too many hands',
        you: `You play ${pct(num(leak, 'VPIP'))} of the hands you’re dealt`,
        aim: aimRange(num(leak, 'VPIP')),
        tip: 'Weak hands cost a little every time and rarely win big pots. Fold more of them, especially from the early and middle seats.',
      };
    case 'TOO_FEW_HANDS':
      return {
        title: 'You fold too many hands',
        you: `You play only ${pct(num(leak, 'VPIP'))} of the hands you’re dealt`,
        aim: aimRange(num(leak, 'VPIP')),
        tip: 'From the last seats before the blinds, raise more hands: suited cards, connected cards and any ace. The blinds fold often, and you act last after the flop.',
      };
    case 'RARELY_RERAISES':
      return {
        title: 'You rarely re-raise before the flop',
        you: `You re-raise ${pct(num(leak, 'THREE_BET'))} of the time when someone has raised`,
        aim: aimRange(num(leak, 'THREE_BET')),
        tip: 'Re-raise your best hands for value instead of calling, and now and then a hand like a suited ace. Players who only call are easy to read.',
      };
    case 'PASSIVE_AFTER_FLOP': {
      const af = num(leak, 'AGGRESSION');
      return {
        title: 'You mostly call after the flop',
        you: `You bet or raise ${formatValue(af?.value ?? null, 'x')} times for every call`,
        aim: aimRange(af, 'x'),
        tip: 'Calling only wins when you have the best hand at the end. Betting can also win when everyone folds. Bet your good hands and your best draws.',
      };
    }
    case 'RARELY_CBETS':
      return {
        title: 'You rarely follow up your preflop raise',
        you: `You bet the flop ${pct(num(leak, 'CBET'))} of the times you raised before it`,
        aim: aimRange(num(leak, 'CBET')),
        tip: 'Most flops miss most hands. As the raiser, a small bet on the flop often takes the pot right away, even when you missed too.',
      };
    case 'GIVES_UP_ON_FLOP':
      return {
        title: 'You give up on the flop too often',
        you: `You fold ${pct(num(leak, 'FOLD_TO_CBET'))} of the time when the preflop raiser bets the flop`,
        aim: aimRange(num(leak, 'FOLD_TO_CBET')),
        tip: 'The raiser bets most flops whether they hit or not. Keep going with any pair, a good draw, or two high cards when the bet is small.',
      };
    case 'CALLS_DOWN_TOO_OFTEN': {
      const wtsd = num(leak, 'WTSD');
      const wsd = num(leak, 'WSD');
      return {
        title: 'You call down to showdown too often',
        you: `You reach showdown in ${pct(wtsd)} of the flops you see and win ${pct(wsd)} of them`,
        aim: wtsd ? `Aim: showdown in ${formatRange(wtsd)} of flops` : '',
        tip: 'A bet on the river usually means a real hand. Fold one pair to big bets on the turn and river more often, and save your calls for strong hands.',
      };
    }
    default:
      return { title: 'Something to work on', you: '', aim: '', tip: '' };
  }
}

const SEAT_WORDS: Record<CoachExampleResponse['position'], string> = {
  EARLY: 'Early seat',
  MIDDLE: 'Middle seat',
  LATE: 'Late seat',
  BLINDS: 'In the blinds',
};

const STREET_WORDS: Record<string, string> = {
  PRE_FLOP: 'before the flop',
  FLOP: 'on the flop',
  TURN: 'on the turn',
  RIVER: 'on the river',
};

/** "Early seat · folded on the turn", "Late seat · lost at showdown". */
export function exampleText(e: CoachExampleResponse): string {
  let what: string;
  if (e.foldedOn) what = `folded ${STREET_WORDS[e.foldedOn] ?? ''}`.trim();
  else if (e.showdown)
    what = e.net > 0 ? 'won at showdown' : e.net < 0 ? 'lost at showdown' : 'split the pot';
  else what = e.net > 0 ? 'won without a showdown' : 'played to the end';
  return `${SEAT_WORDS[e.position]} · ${what}`;
}

/** The one line under "Things to work on". */
export function leaksSummary(count: number): string {
  if (count === 0) return 'Nothing stands out right now';
  if (count === 1) return '1 thing found';
  return `${count} things found, most important first`;
}

/** The one line under "All your numbers". */
export function numbersSummary(numbers: CoachNumberResponse[]): string {
  const counted = numbers.filter((n) => n.enough && n.value !== null);
  if (counted.length === 0) return 'Not enough hands for these yet';
  const off = counted.filter((n) => !inRange(n)).length;
  if (off === 0) return 'All in the usual winning range';
  return `${off} of ${counted.length} outside the usual winning range`;
}

function list(words: string[]): string {
  return words.length > 1 ? `${words.slice(0, -1).join(', ')} and ${words.at(-1)}` : words[0];
}

const SEAT_WORD: Record<string, string> = {
  EARLY: 'early',
  MIDDLE: 'middle',
  LATE: 'late',
  BLINDS: 'blind',
};

/** The one line under "By seat". */
export function seatsSummary(seats: CoachNumberResponse[]): string {
  const counted = seats.filter((s) => s.enough && s.value !== null);
  if (counted.length === 0) return 'Not enough hands from each seat yet';
  const seatWord = (s: CoachNumberResponse) => SEAT_WORD[s.key] ?? s.key.toLowerCase();
  const high = counted.filter((s) => s.value! > s.high).map(seatWord);
  const low = counted.filter((s) => s.value! < s.low).map(seatWord);
  if (high.length) return `Too many hands from the ${list(high)} seats`;
  if (low.length) return `Too few hands from the ${list(low)} seats`;
  return 'Right for every seat';
}

/** The one line under "Practice vs real tables": the bigger gap in hands played, if any. */
export function compareSummary(report: CoachReportResponse): string {
  const { real, practice } = report.compare;
  if (real.hands === 0 || practice.hands === 0) {
    return real.hands === 0
      ? 'No real-table hands in this period yet'
      : 'No practice hands in this period yet';
  }
  const r = real.numbers.find((n) => n.key === 'VPIP')?.value ?? null;
  const p = practice.numbers.find((n) => n.key === 'VPIP')?.value ?? null;
  if (r === null || p === null) return 'Side by side';
  const gap = Math.round(r - p);
  if (gap === 0) return 'You play as many hands at real tables as in practice';
  return `You play ${Math.abs(gap)} ${gap > 0 ? 'more' : 'fewer'} hands in 100 at real tables`;
}

/** "Doing well: …" from the best strength, or null. */
export function strengthText(report: CoachReportResponse): string | null {
  const key = report.strengths[0];
  const n = key ? report.numbers.find((x) => x.key === key) : undefined;
  if (!n) return null;
  const info = metricInfo(key);
  return `${info.name} (${formatValue(n.value, info.unit)}) is right where winning players are.`;
}

/** What the 12-week graph shows, in one sentence. */
export function trendSummary(weeks: CoachWeekResponse[]): string {
  const played = weeks.filter((w) => w.hands > 0 && w.vpip !== null && w.pfr !== null);
  if (played.length < 2) return 'Play over a few weeks to see how your game changes.';
  const first = played[0];
  const last = played.at(-1)!;
  const fewer = last.vpip! < first.vpip!;
  const raiseMore = last.pfr! > first.pfr!;
  if (fewer && raiseMore) {
    return 'You’re moving the right way: playing fewer hands and raising more of them.';
  }
  return `Hands you play went from ${formatValue(first.vpip)} to ${formatValue(last.vpip)}, hands you raise from ${formatValue(first.pfr)} to ${formatValue(last.pfr)}.`;
}

const weekFormat = new Intl.DateTimeFormat('en-US', {
  month: 'short',
  day: 'numeric',
  timeZone: 'UTC',
});

/** "Dec 8" for a week starting 2026-12-08. */
export function weekLabel(weekStart: string): string {
  return weekFormat.format(new Date(`${weekStart}T00:00:00Z`));
}
