import { describe, expect, it } from 'vitest';
import { aliceToAct } from '../../test/tableFixtures';
import { betPresets, betVerb } from './betSizing';

describe('betSizing', () => {
  it('offers min, half pot, pot and all-in raise sizes', () => {
    // Pot 20 facing a bet of 2 with 1 in: calling makes 21, so a pot raise goes to 2 + 21 = 23.
    expect(betPresets(aliceToAct({ potTotal: 20 }))).toEqual([
      { label: 'Min', amount: 4 },
      { label: '½ pot', amount: 13 },
      { label: 'Pot', amount: 23 },
      { label: 'All-in', amount: 200 },
    ]);
  });

  it('keeps sizes inside what is allowed and drops repeats', () => {
    const state = aliceToAct({
      potTotal: 500,
      legalActions: { ...aliceToAct().legalActions, maxRaiseTo: 199 },
    });
    expect(betPresets(state).map((p) => p.amount)).toEqual([4, 199]);
  });

  it('says bet, raise to or all-in', () => {
    expect(betVerb(aliceToAct(), 10)).toBe('Raise to');
    expect(betVerb(aliceToAct({ currentBet: 0 }), 10)).toBe('Bet');
    expect(betVerb(aliceToAct(), 200)).toBe('All-in');
  });
});
