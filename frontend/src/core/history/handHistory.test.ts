import { describe, expect, it } from 'vitest';
import { detail, summary } from '../../test/historyFixtures';
import {
  actionText,
  dayLabel,
  groupByDay,
  playerStatus,
  resultLines,
  signedChips,
  streets,
  summaryText,
} from './handHistory';

describe('hand history text', () => {
  it('signs chip results with a real minus sign', () => {
    expect(signedChips(1250)).toBe('+1,250');
    expect(signedChips(-1070)).toBe('−1,070');
    expect(signedChips(0)).toBe('0');
  });

  it('describes how a hand ended', () => {
    expect(summaryText(summary())).toEqual({ result: 'Won at showdown', detail: 'Pair of Kings' });
    expect(summaryText(summary({ result: 'FOLDED', foldedOn: 'FLOP', handName: null }))).toEqual({
      result: 'Folded',
      detail: 'On the flop',
    });
    expect(summaryText(summary({ result: 'WON', handName: null })).detail).toBe('Everyone folded');
  });

  it('words each action', () => {
    const a = { seat: 0, street: 'PRE_FLOP' as const, amount: 25, streetTotal: 35 };
    expect(actionText({ ...a, type: 'RAISE' })).toBe('raises to 35');
    expect(actionText({ ...a, type: 'RAISE', streetTotal: null })).toBe('raises 25');
    expect(actionText({ ...a, type: 'BIG_BLIND', amount: 10 })).toBe('posts big blind 10');
    expect(actionText({ ...a, type: 'CALL' })).toBe('calls 25');
    expect(actionText({ ...a, type: 'ALL_IN', streetTotal: 1200 })).toBe('is all in for 1,200');
    expect(actionText({ ...a, type: 'RETURNED', amount: 20, streetTotal: null })).toBe(
      'takes back 20 nobody called',
    );
  });

  it('splits the hand into streets with the pot before each', () => {
    const groups = streets(detail());
    expect(groups.map((g) => [g.street, g.cards, g.potBefore, g.actions.length])).toEqual([
      ['PRE_FLOP', [], 0, 5],
      ['FLOP', ['Kh', '7d', '2c'], 75, 3],
      ['TURN', ['9s'], 195, 0],
      ['RIVER', ['3h'], 195, 0],
    ]);
  });

  it('leaves out streets that were never dealt', () => {
    const groups = streets(detail({ board: [], actions: detail().actions.slice(0, 4) }));
    expect(groups.map((g) => g.street)).toEqual(['PRE_FLOP']);
  });

  it('lists the showdown, then the winners', () => {
    expect(resultLines(detail())).toEqual([
      { seat: 0, text: 'shows Pair of Kings' },
      { seat: 2, text: 'mucks' },
      { seat: 0, text: 'wins 195 from the pot with Pair of Kings' },
    ]);
  });

  it('says how each player finished', () => {
    const [alice, bob, deleted] = detail().players;
    expect(playerStatus(alice)).toBe('Pair of Kings');
    expect(playerStatus(bob)).toBe('Folded before the flop');
    expect(playerStatus(deleted)).toBe('Mucked at showdown');
  });

  it('groups hands by day in the viewer time zone', () => {
    const now = new Date(2026, 11, 4, 18, 0);
    const at = (d: number, h: number) => new Date(2026, 11, d, h, 0).toISOString();
    expect(dayLabel(at(4, 9), now)).toBe('Today');
    expect(dayLabel(at(3, 23), now)).toBe('Yesterday');
    expect(dayLabel(at(1, 12), now)).toBe('Tuesday, December 1');
    expect(dayLabel(new Date(2025, 0, 2).toISOString(), now)).toBe('January 2, 2025');
    const groups = groupByDay(
      [{ endedAt: at(4, 9) }, { endedAt: at(4, 8) }, { endedAt: at(3, 8) }],
      now,
    );
    expect(groups.map((g) => [g.label, g.hands.length])).toEqual([
      ['Today', 2],
      ['Yesterday', 1],
    ]);
  });
});
