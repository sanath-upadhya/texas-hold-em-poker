/**
 * The words of the practice coach: the server sends codes and numbers (what to do, why, how the
 * move went) and these turn them into what the player reads.
 */
import type { CoachHintResponse, CoachNoteResponse } from '../api/types';

type Move = CoachHintResponse['move'];

const chipFormat = new Intl.NumberFormat('en-US');
const chips = (n: number) => chipFormat.format(n);

/** "Coach: raise to 130" */
export function hintTitle(hint: Pick<CoachHintResponse, 'move' | 'amount'>): string {
  return `Coach: ${suggestion(hint.move, hint.amount)}`;
}

/** The move as an instruction: "fold", "call 40", "raise to 130", "go all in". */
export function suggestion(move: Move, amount: number): string {
  switch (move) {
    case 'FOLD':
      return 'fold';
    case 'CHECK':
      return 'check';
    case 'CALL':
      return `call ${chips(amount)}`;
    case 'BET':
      return `bet ${chips(amount)}`;
    case 'RAISE':
      return `raise to ${chips(amount)}`;
    case 'ALL_IN':
      return 'go all in';
  }
}

const MADE: Record<CoachHintResponse['made'], string> = {
  PREFLOP: '',
  NOTHING: 'No pair',
  WEAK_PAIR: 'A low pair',
  SECOND_PAIR: 'Second pair',
  TOP_PAIR: 'Top pair',
  OVERPAIR: 'An overpair',
  TWO_PAIR: 'Two pair',
  TRIPS: 'Three of a kind',
  STRAIGHT: 'A straight',
  FLUSH: 'A flush',
  FULL_HOUSE: 'A full house',
  QUADS: 'Four of a kind',
  STRAIGHT_FLUSH: 'A straight flush',
  PLAYING_THE_BOARD: 'Your best hand is all on the board',
};

const DRAW: Record<CoachHintResponse['draw'], string> = {
  NONE: '',
  GUTSHOT: 'an inside straight draw',
  OPEN_ENDED: 'an open-ended straight draw',
  FLUSH_DRAW: 'a flush draw',
  FLUSH_AND_STRAIGHT_DRAW: 'flush and straight draws',
};

/** What the player holds, in a few words: "Top pair", "No pair, with a flush draw". */
export function handLine(
  hint: Pick<CoachHintResponse, 'made' | 'draw' | 'startingTopPercent'>,
): string {
  if (hint.made === 'PREFLOP') {
    return hint.startingTopPercent <= 50
      ? `Top ${hint.startingTopPercent}% of starting hands`
      : 'Weaker than most starting hands';
  }
  const draw = DRAW[hint.draw];
  return draw ? `${MADE[hint.made]}, with ${draw}` : MADE[hint.made];
}

function joinNames(parts: string[]): string {
  if (parts.length <= 1) return parts.join('');
  return `${parts.slice(0, -1).join(', ')} and ${parts[parts.length - 1]}`;
}

const REASON: Record<CoachHintResponse['reason'], (preflop: boolean) => string> = {
  OPEN_RAISE: () =>
    "A hand this strong is worth a raise: it builds the pot while you're likely ahead, and can win the blinds right away.",
  FREE_CHECK: (preflop) =>
    `Not strong enough to raise, but checking is free, so see the ${preflop ? 'flop' : 'next card'} for nothing.`,
  TOO_WEAK_TO_OPEN: () =>
    'Hands this weak lose more than they win from here. Save your chips for a better one.',
  RERAISE: () => "Strong enough to raise again: you're likely ahead of the hands that raise here.",
  PRICE_IS_RIGHT: () => 'You win more often than the call needs, so calling wins chips over time.',
  PRICE_TOO_HIGH: () => 'You win less often than the call needs, so calling loses chips over time.',
  VALUE_BET: () => "You're likely ahead, so bet: worse hands may pay you off.",
  VALUE_RAISE: () =>
    "You're well ahead of what they likely have, so raise to get more chips in now.",
  CHECK_BEHIND: () => 'Not strong enough to bet for value, and checking is free.',
};

/** The "Why?" text: what the bots likely hold, the odds, the price, and the reason. */
export function whyText(hint: CoachHintResponse): string {
  const parts: string[] = [];
  if (hint.reads.length > 0) {
    const reads = hint.reads.map((r, i) =>
      i === 0
        ? `${r.name} likely holds about the best ${r.topPercent}% of hands`
        : `${r.name} the best ${r.topPercent}%`,
    );
    parts.push(`From how they bet, ${joinNames(reads)}.`);
    parts.push(`Against those you win about ${hint.winPercent} times in 100.`);
  } else {
    parts.push(
      `Against ${hint.opponents === 1 ? "your opponent's" : `${hint.opponents} players'`} likely hands you win about ${hint.winPercent} times in 100.`,
    );
  }
  if (hint.callAmount > 0) {
    parts.push(
      `Calling ${chips(hint.callAmount)} to win ${chips(hint.pot + hint.callAmount)} needs ${hint.neededPercent} in 100.`,
    );
  }
  parts.push(REASON[hint.reason](hint.street === 'PRE_FLOP'));
  return parts.join(' ');
}

const NOUN: Record<Move, string> = {
  FOLD: 'fold',
  CHECK: 'check',
  CALL: 'call',
  BET: 'bet',
  RAISE: 'raise',
  ALL_IN: 'all in',
};

const PAST: Record<Move, string> = {
  FOLD: 'folded',
  CHECK: 'checked',
  CALL: 'called',
  BET: 'bet',
  RAISE: 'raised',
  ALL_IN: 'went all in',
};

/** "Good raise", "Could be better: you called", "Costly: you folded". */
export function noteTitle(note: Pick<CoachNoteResponse, 'verdict' | 'played'>): string {
  switch (note.verdict) {
    case 'GOOD':
      return `Good ${NOUN[note.played]}`;
    case 'COULD_BE_BETTER':
      return `Could be better: you ${PAST[note.played]}`;
    case 'COSTLY':
      return `Costly: you ${PAST[note.played]}`;
  }
}

const group = (m: Move) => (m === 'FOLD' ? 0 : m === 'CHECK' || m === 'CALL' ? 1 : 2);

/** One or two sentences on how the move compared with the coach's suggestion. */
export function noteText(note: CoachNoteResponse): string {
  const odds =
    note.neededPercent > 0
      ? `You were winning about ${note.winPercent} times in 100, and the call needed ${note.neededPercent}.`
      : `You were winning about ${note.winPercent} times in 100.`;
  const suggested = suggestion(note.suggested, note.suggestedAmount);
  if (note.verdict === 'GOOD') {
    if (group(note.played) === group(note.suggested)) {
      return "That's the move the coach suggested.";
    }
    return `${odds} A close one, so either was fine.`;
  }
  if (group(note.played) === group(note.suggested)) {
    return `Bigger than this hand needs. The coach suggested you ${suggested}.`;
  }
  const cost =
    note.cost > 0
      ? ` That gave up about ${chips(note.cost)} chips on average.`
      : group(note.played) < group(note.suggested) && note.played !== 'FOLD'
        ? ' Not a mistake, just smaller: betting wins more from worse hands.'
        : '';
  return `${odds} The coach suggested you ${suggested}.${cost}`;
}
