import type { TableStateResponse } from '../api/types';
import type { ServerMessage, TableEvent } from './messages';

/** A finished hand, kept on screen until the next one starts. */
export interface HandResult {
  handNumber: number;
  board: string[];
  /** Cards turned face up at showdown or shown after the hand, by seat. */
  shown: Record<number, { cards: string[]; rank?: string }>;
  /** Seats that mucked at showdown (their cards stay hidden unless they show them later). */
  mucked: number[];
  /** Chips won, by seat. */
  winnings: Record<number, number>;
  /** The viewer's own hole cards in that hand, if they had any. */
  yourCards: string[];
}

/** Everything the table screen shows, built from server messages. Plain data, no React. */
export interface TableView {
  state: TableStateResponse | null;
  /** When `state` arrived (ms), to count the action clock down from. */
  receivedAt: number;
  /** The last thing each seat did this street ("Call 20"), cleared on each new street. */
  lastActions: Record<number, string>;
  /** Set when a hand ends, cleared when the next starts. */
  result: HandResult | null;
  /** The hand in progress, collected for `result`. */
  current: HandResult | null;
}

export const emptyTableView: TableView = {
  state: null,
  receivedAt: 0,
  lastActions: {},
  result: null,
  current: null,
};

const ACTION_LABEL: Record<string, string> = {
  FOLD: 'Fold',
  CHECK: 'Check',
  CALL: 'Call',
  BET: 'Bet',
  RAISE: 'Raise to',
  ALL_IN: 'All-in',
};

const BLIND_LABEL: Record<string, string> = { ANTE: 'Ante', SMALL_BLIND: 'SB', BIG_BLIND: 'BB' };

function newHand(handNumber: number): HandResult {
  return { handNumber, board: [], shown: {}, mucked: [], winnings: {}, yourCards: [] };
}

/** Applies one `state` message: the new state, plus what its events add (labels, results). */
export function applyState(
  view: TableView,
  state: TableStateResponse,
  events: TableEvent[],
  now: number,
): TableView {
  let lastActions = view.lastActions;
  let result = view.result;
  let current = view.current;

  for (const event of events) {
    switch (event.type) {
      case 'HandStarted':
        current = newHand(event.handNumber);
        result = null;
        lastActions = {};
        break;
      case 'ForcedBetPosted':
        lastActions = {
          ...lastActions,
          [event.seat]: `${BLIND_LABEL[event.bet] ?? 'Post'} ${event.amount}`,
        };
        break;
      case 'ActionTaken': {
        const label = ACTION_LABEL[event.action] ?? event.action;
        const amount = event.action === 'FOLD' || event.action === 'CHECK' ? '' : event.streetBet;
        lastActions = { ...lastActions, [event.seat]: `${label} ${amount}`.trim() };
        break;
      }
      case 'StreetDealt':
        lastActions = {};
        if (current) current = { ...current, board: event.board };
        break;
      case 'HandShown':
        if (current)
          current = {
            ...current,
            shown: { ...current.shown, [event.seat]: { cards: event.cards, rank: event.rank } },
          };
        break;
      case 'HandMucked':
        if (current) current = { ...current, mucked: [...current.mucked, event.seat] };
        break;
      case 'CardsShown':
        if (result?.handNumber === event.handNumber)
          result = {
            ...result,
            shown: {
              ...result.shown,
              [event.seat]: { cards: event.cards, rank: event.rank ?? undefined },
            },
            mucked: result.mucked.filter((s) => s !== event.seat),
          };
        break;
      case 'PotAwarded':
        if (current) {
          const winnings = { ...current.winnings };
          for (const [seat, won] of Object.entries(event.winnings)) {
            winnings[Number(seat)] = (winnings[Number(seat)] ?? 0) + won;
          }
          current = { ...current, winnings };
        }
        break;
      case 'HandEnded':
        if (current) result = current;
        current = null;
        lastActions = {};
        break;
    }
  }

  // Remember what we can only see while the hand runs: the board and our own cards.
  if (current && state.street !== 'WAITING') {
    const mine = state.seats.find((s) => s.seat === state.yourSeat)?.holeCards ?? [];
    current = {
      ...current,
      board: state.board.length > 0 ? state.board : current.board,
      yourCards: mine.length > 0 ? mine : current.yourCards,
    };
  }
  // Joined in the middle of a hand: start collecting from here.
  if (!current && state.street !== 'WAITING' && !events.some((e) => e.type === 'HandEnded')) {
    current = { ...newHand(state.handNumber), board: state.board };
  }

  return { state, receivedAt: now, lastActions, result, current };
}

/** Applies a server message for this table; anything else leaves the view as it was. */
export function reduce(view: TableView, message: ServerMessage, now: number): TableView {
  if (message.type !== 'state') return view;
  return applyState(view, message.state, message.events, now);
}

/** Milliseconds left on the action clock at `now`: the action time first, then the time bank. */
export function clockLeft(view: TableView, now: number): { actionMs: number; timeBankMs: number } {
  const clock = view.state?.actionClock;
  if (!clock || clock.seat < 0) return { actionMs: 0, timeBankMs: 0 };
  const elapsed = Math.max(0, now - view.receivedAt);
  const actionMs = Math.max(0, clock.actionMsLeft - elapsed);
  const overflow = Math.max(0, elapsed - clock.actionMsLeft);
  return { actionMs, timeBankMs: Math.max(0, clock.timeBankMsLeft - overflow) };
}

const RANK_NAMES: Record<string, string> = {
  HIGH_CARD: 'High card',
  ONE_PAIR: 'One pair',
  TWO_PAIR: 'Two pair',
  THREE_OF_A_KIND: 'Three of a kind',
  STRAIGHT: 'Straight',
  FLUSH: 'Flush',
  FULL_HOUSE: 'Full house',
  FOUR_OF_A_KIND: 'Four of a kind',
  STRAIGHT_FLUSH: 'Straight flush',
};

/** `FULL_HOUSE` → `Full house`. */
export function handRankName(rank: string): string {
  return RANK_NAMES[rank] ?? rank.charAt(0) + rank.slice(1).toLowerCase().replaceAll('_', ' ');
}
