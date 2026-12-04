import { describe, expect, it } from 'vitest';
import { aliceToAct, tableState } from '../../test/tableFixtures';
import type { TableEvent } from './messages';
import { applyState, clockLeft, emptyTableView, handRankName } from './tableView';

const started: TableEvent[] = [
  { type: 'HandStarted', handNumber: 1, buttonSeat: 2 },
  { type: 'ForcedBetPosted', seat: 2, bet: 'SMALL_BLIND', amount: 1, allIn: false },
  { type: 'ForcedBetPosted', seat: 0, bet: 'BIG_BLIND', amount: 2, allIn: false },
];

describe('tableView', () => {
  it('labels what each seat did this street and clears the labels on the next', () => {
    let view = applyState(emptyTableView, aliceToAct(), started, 0);
    expect(view.lastActions).toEqual({ 2: 'SB 1', 0: 'BB 2' });

    view = applyState(
      view,
      aliceToAct(),
      [{ type: 'ActionTaken', seat: 2, action: 'RAISE', added: 5, streetBet: 6, stack: 194 }],
      0,
    );
    expect(view.lastActions[2]).toBe('Raise to 6');

    view = applyState(
      view,
      aliceToAct({ street: 'FLOP', board: ['2c', '7d', 'Jh'] }),
      [
        {
          type: 'StreetDealt',
          street: 'FLOP',
          cards: ['2c', '7d', 'Jh'],
          board: ['2c', '7d', 'Jh'],
        },
      ],
      0,
    );
    expect(view.lastActions).toEqual({});
  });

  it('keeps the finished hand (board, shown cards, winnings, own cards) until the next starts', () => {
    let view = applyState(emptyTableView, aliceToAct(), started, 0);
    view = applyState(
      view,
      aliceToAct({ street: 'RIVER', board: ['2c', '7d', 'Jh', 'Qs', '3c'] }),
      [],
      0,
    );
    view = applyState(
      view,
      tableState({ yourSeat: 2, handNumber: 1 }),
      [
        { type: 'HandShown', seat: 2, cards: ['As', 'Kd'], rank: 'HIGH_CARD', bestFive: [] },
        { type: 'HandShown', seat: 0, cards: ['Jc', '9c'], rank: 'ONE_PAIR', bestFive: [] },
        {
          type: 'PotAwarded',
          potIndex: 0,
          amount: 40,
          eligibleSeats: [0, 2],
          winnings: { '0': 40 },
        },
        { type: 'HandEnded', handNumber: 1 },
      ],
      0,
    );

    expect(view.current).toBeNull();
    expect(view.result).toEqual({
      handNumber: 1,
      board: ['2c', '7d', 'Jh', 'Qs', '3c'],
      shown: {
        2: { cards: ['As', 'Kd'], rank: 'HIGH_CARD' },
        0: { cards: ['Jc', '9c'], rank: 'ONE_PAIR' },
      },
      mucked: [],
      winnings: { 0: 40 },
      yourCards: ['As', 'Kd'],
    });

    view = applyState(view, aliceToAct({ handNumber: 2 }), [started[0]], 0);
    expect(view.result).toBeNull();
  });

  it('marks mucked seats and turns up cards shown after the hand', () => {
    let view = applyState(emptyTableView, aliceToAct(), started, 0);
    view = applyState(
      view,
      tableState({ yourSeat: 2, handNumber: 1 }),
      [
        { type: 'HandShown', seat: 0, cards: ['Jc', '9c'], rank: 'ONE_PAIR', bestFive: [] },
        { type: 'HandMucked', seat: 2 },
        {
          type: 'PotAwarded',
          potIndex: 0,
          amount: 40,
          eligibleSeats: [0, 2],
          winnings: { '0': 40 },
        },
        { type: 'HandEnded', handNumber: 1 },
      ],
      0,
    );
    expect(view.result?.mucked).toEqual([2]);
    expect(view.result?.shown[2]).toBeUndefined();

    const shownLate: TableEvent = {
      type: 'CardsShown',
      handNumber: 1,
      seat: 2,
      cards: ['As', 'Kd'],
      rank: 'HIGH_CARD',
    };
    view = applyState(view, tableState({ yourSeat: 2, handNumber: 1 }), [shownLate], 0);
    expect(view.result?.mucked).toEqual([]);
    expect(view.result?.shown[2]).toEqual({ cards: ['As', 'Kd'], rank: 'HIGH_CARD' });

    // A show from an older hand is ignored.
    view = applyState(
      view,
      tableState({ yourSeat: 2, handNumber: 1 }),
      [{ ...shownLate, handNumber: 0, seat: 0, cards: ['2c', '2d'] }],
      0,
    );
    expect(view.result?.shown[0]).toEqual({ cards: ['Jc', '9c'], rank: 'ONE_PAIR' });
  });

  it('counts the action clock down from when the state arrived, then the time bank', () => {
    const view = applyState(
      emptyTableView,
      aliceToAct({ actionClock: { seat: 2, actionMsLeft: 10_000, timeBankMsLeft: 45_000 } }),
      [],
      1_000,
    );
    expect(clockLeft(view, 4_000)).toEqual({ actionMs: 7_000, timeBankMs: 45_000 });
    expect(clockLeft(view, 16_000)).toEqual({ actionMs: 0, timeBankMs: 40_000 });
    expect(clockLeft(view, 100_000)).toEqual({ actionMs: 0, timeBankMs: 0 });
  });

  it('names hand ranks', () => {
    expect(handRankName('FULL_HOUSE')).toBe('Full house');
    expect(handRankName('ONE_PAIR')).toBe('One pair');
  });
});
