import type {
  HandActionResponse,
  HandDetailResponse,
  HandPlayerResponse,
  HandSummaryResponse,
} from '../api/types';

// Words and groupings for the hand history screens. No React, so the mobile app can reuse it.

const chips = new Intl.NumberFormat('en-US');

export type Street = HandActionResponse['street'];
export type HandResult = HandSummaryResponse['result'];

/** "+675", "−1,070" (a real minus sign) or "0". */
export function signedChips(n: number): string {
  if (n > 0) return `+${chips.format(n)}`;
  if (n < 0) return `−${chips.format(-n)}`;
  return '0';
}

const RESULT: Record<HandResult, string> = {
  WON: 'Won',
  WON_SHOWDOWN: 'Won at showdown',
  SPLIT: 'Split pot',
  LOST_SHOWDOWN: 'Lost at showdown',
  FOLDED: 'Folded',
};

const FOLDED_ON: Record<Street, string> = {
  PRE_FLOP: 'Before the flop',
  FLOP: 'On the flop',
  TURN: 'On the turn',
  RIVER: 'On the river',
  SHOWDOWN: 'At showdown',
};

export const STREET_NAME: Record<Street, string> = {
  PRE_FLOP: 'Preflop',
  FLOP: 'Flop',
  TURN: 'Turn',
  RIVER: 'River',
  SHOWDOWN: 'Showdown',
};

/** The two halves of a history row's headline: "Won at showdown" · "Pair of Kings". */
export function summaryText(hand: HandSummaryResponse): { result: string; detail: string } {
  let detail: string;
  if (hand.result === 'FOLDED') detail = hand.foldedOn ? FOLDED_ON[hand.foldedOn] : '';
  else if (hand.result === 'WON') detail = 'Everyone folded';
  else detail = hand.handName ?? '';
  return { result: RESULT[hand.result], detail };
}

/** What a player did, after their name: "raises to 35", "posts big blind 10". */
export function actionText(a: HandActionResponse): string {
  const amount = chips.format(a.amount);
  switch (a.type) {
    case 'ANTE':
      return `posts ante ${amount}`;
    case 'SMALL_BLIND':
      return `posts small blind ${amount}`;
    case 'BIG_BLIND':
      return `posts big blind ${amount}`;
    case 'FOLD':
      return 'folds';
    case 'CHECK':
      return 'checks';
    case 'CALL':
      return `calls ${amount}`;
    case 'BET':
      return `bets ${amount}`;
    case 'RAISE':
      return a.streetTotal === null
        ? `raises ${amount}`
        : `raises to ${chips.format(a.streetTotal)}`;
    case 'ALL_IN':
      return `is all in for ${chips.format(a.streetTotal ?? a.amount)}`;
    case 'RETURNED':
      return `takes back ${amount} nobody called`;
  }
}

export interface StreetGroup {
  street: Street;
  /** The cards this street dealt (none before the flop). */
  cards: string[];
  /** Chips in the pot when the street began (0 before the flop). */
  potBefore: number;
  actions: HandActionResponse[];
}

const BETTING_STREETS: Street[] = ['PRE_FLOP', 'FLOP', 'TURN', 'RIVER'];
const BOARD_SLICE: Record<string, [number, number]> = {
  PRE_FLOP: [0, 0],
  FLOP: [0, 3],
  TURN: [3, 4],
  RIVER: [4, 5],
};

/**
 * The hand street by street: each street that was dealt or had any action, with its new board
 * cards and the pot before it. Streets dealt after everyone was all in show with no actions.
 */
export function streets(hand: HandDetailResponse): StreetGroup[] {
  const groups: StreetGroup[] = [];
  let pot = 0;
  for (const street of BETTING_STREETS) {
    const actions = hand.actions.filter((a) => a.street === street);
    const [from, to] = BOARD_SLICE[street];
    const cards = hand.board.slice(from, to);
    const dealt = street === 'PRE_FLOP' || hand.board.length >= to;
    if (dealt && (actions.length > 0 || cards.length > 0)) {
      groups.push({ street, cards, potBefore: pot, actions });
    }
    for (const a of actions) pot += a.type === 'RETURNED' ? -a.amount : a.amount;
  }
  return groups;
}

export interface ResultLine {
  seat: number;
  text: string;
}

/** The end of the hand: who showed or mucked, then who won which pot. */
export function resultLines(hand: HandDetailResponse): ResultLine[] {
  const lines: ResultLine[] = [];
  for (const p of hand.players) {
    if (p.outcome === 'SHOWDOWN') {
      lines.push({ seat: p.seat, text: p.handName ? `shows ${p.handName}` : 'shows' });
    } else if (p.outcome === 'MUCKED') {
      lines.push({ seat: p.seat, text: 'mucks' });
    }
  }
  const bySeat = new Map(hand.players.map((p) => [p.seat, p]));
  const onePot = hand.pots.length === 1;
  for (const pot of hand.pots) {
    const potName = onePot ? 'the pot' : pot.index === 0 ? 'the main pot' : `side pot ${pot.index}`;
    for (const w of pot.winners) {
      const name = bySeat.get(w.seat)?.handName;
      const split = pot.winners.length > 1 ? ' (split)' : '';
      const withHand = name && atShowdown(hand) ? ` with ${name}` : '';
      lines.push({
        seat: w.seat,
        text: `wins ${chips.format(w.amount)} from ${potName}${split}${withHand}`,
      });
    }
  }
  return lines;
}

/** True if any player showed or mucked at the end (else everyone else folded). */
export function atShowdown(hand: HandDetailResponse): boolean {
  return hand.players.some((p) => p.outcome === 'SHOWDOWN' || p.outcome === 'MUCKED');
}

/** A line under each player's name: their hand, or how they went out. */
export function playerStatus(p: HandPlayerResponse): string {
  switch (p.outcome) {
    case 'SHOWDOWN':
      return p.handName ?? 'Showed';
    case 'MUCKED':
      return p.handName ? `Mucked ${p.handName}` : 'Mucked at showdown';
    case 'FOLDED':
      return p.foldedOn ? `Folded ${FOLDED_ON[p.foldedOn].toLowerCase()}` : 'Folded';
    case 'WON_UNCONTESTED':
      return 'Everyone else folded';
  }
}

const dayFormat = new Intl.DateTimeFormat('en-US', {
  weekday: 'long',
  month: 'long',
  day: 'numeric',
});
const dayWithYear = new Intl.DateTimeFormat('en-US', { dateStyle: 'long' });

function dayKey(d: Date) {
  return `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;
}

/** "Today", "Yesterday", "Tuesday, December 1", or with the year when it isn't this year. */
export function dayLabel(iso: string, now: Date): string {
  const d = new Date(iso);
  if (dayKey(d) === dayKey(now)) return 'Today';
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (dayKey(d) === dayKey(yesterday)) return 'Yesterday';
  return d.getFullYear() === now.getFullYear() ? dayFormat.format(d) : dayWithYear.format(d);
}

/** Hands (newest first) grouped by the day they ended, in the viewer's time zone. */
export function groupByDay<T extends { endedAt: string }>(
  hands: T[],
  now: Date,
): { label: string; hands: T[] }[] {
  const groups: { label: string; hands: T[] }[] = [];
  for (const hand of hands) {
    const label = dayLabel(hand.endedAt, now);
    const last = groups.at(-1);
    if (last?.label === label) last.hands.push(hand);
    else groups.push({ label, hands: [hand] });
  }
  return groups;
}
