import type { HandDetailResponse, HandListResponse, HandSummaryResponse } from '../core/api/types';

export function summary(overrides: Partial<HandSummaryResponse> = {}): HandSummaryResponse {
  return {
    id: 1284,
    tableName: 'Main Street',
    privateTable: false,
    practice: false,
    smallBlind: 5,
    bigBlind: 10,
    ante: 0,
    endedAt: '2026-12-04T17:12:00Z',
    holeCards: ['Ks', 'Qs'],
    result: 'WON_SHOWDOWN',
    foldedOn: null,
    handName: 'Pair of Kings',
    pot: 1250,
    netResult: 675,
    ...overrides,
  };
}

export function list(hands: HandSummaryResponse[], hasMore = false): HandListResponse {
  return { hands, hasMore };
}

export const stats = { handsPlayed: 128, handsWon: 31, netResult: 4820 };

/**
 * alice (button) raises and bets her pair of kings; bob folds the small blind; a deleted player in
 * the big blind calls down and mucks.
 */
export function detail(overrides: Partial<HandDetailResponse> = {}): HandDetailResponse {
  return {
    id: 1284,
    tableName: 'Main Street',
    privateTable: false,
    practice: false,
    handNumber: 1284,
    smallBlind: 5,
    bigBlind: 10,
    ante: 0,
    speed: 'Normal',
    startedAt: '2026-12-04T17:10:00Z',
    endedAt: '2026-12-04T17:12:00Z',
    board: ['Kh', '7d', '2c', '9s', '3h'],
    pot: 195,
    players: [
      {
        seat: 0,
        name: 'alice',
        avatar: 'FOX',
        deleted: false,
        you: true,
        position: 'BTN',
        startingStack: 1000,
        cards: ['Ks', 'Qs'],
        outcome: 'SHOWDOWN',
        foldedOn: null,
        handName: 'Pair of Kings',
        netResult: 100,
      },
      {
        seat: 1,
        name: 'bob',
        avatar: 'OWL',
        deleted: false,
        you: false,
        position: 'SB',
        startingStack: 1000,
        cards: null,
        outcome: 'FOLDED',
        foldedOn: 'PRE_FLOP',
        handName: null,
        netResult: -5,
      },
      {
        seat: 2,
        name: 'Deleted player',
        avatar: null,
        deleted: true,
        you: false,
        position: 'BB',
        startingStack: 1000,
        cards: null,
        outcome: 'MUCKED',
        foldedOn: null,
        handName: null,
        netResult: -95,
      },
    ],
    actions: [
      { seat: 1, street: 'PRE_FLOP', type: 'SMALL_BLIND', amount: 5, streetTotal: 5 },
      { seat: 2, street: 'PRE_FLOP', type: 'BIG_BLIND', amount: 10, streetTotal: 10 },
      { seat: 0, street: 'PRE_FLOP', type: 'RAISE', amount: 35, streetTotal: 35 },
      { seat: 1, street: 'PRE_FLOP', type: 'FOLD', amount: 0, streetTotal: 5 },
      { seat: 2, street: 'PRE_FLOP', type: 'CALL', amount: 25, streetTotal: 35 },
      { seat: 2, street: 'FLOP', type: 'CHECK', amount: 0, streetTotal: 0 },
      { seat: 0, street: 'FLOP', type: 'BET', amount: 60, streetTotal: 60 },
      { seat: 2, street: 'FLOP', type: 'CALL', amount: 60, streetTotal: 60 },
    ],
    pots: [{ index: 0, amount: 195, winners: [{ seat: 0, amount: 195 }] }],
    olderId: 1283,
    newerId: null,
    ...overrides,
  };
}
