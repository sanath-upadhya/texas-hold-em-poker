import { describe, expect, it } from 'vitest';
import type { CoachHintResponse, CoachNoteResponse } from '../api/types';
import { handLine, hintTitle, noteText, noteTitle, whyText } from './coach';

const hint: CoachHintResponse = {
  handNumber: 3,
  street: 'FLOP',
  winPercent: 72,
  neededPercent: 25,
  move: 'RAISE',
  amount: 130,
  reason: 'VALUE_RAISE',
  made: 'TOP_PAIR',
  draw: 'NONE',
  startingTopPercent: 6,
  opponents: 1,
  pot: 120,
  callAmount: 40,
  reads: [{ seat: 2, name: 'Nova', topPercent: 45 }],
};

const note: CoachNoteResponse = {
  handNumber: 3,
  street: 'FLOP',
  played: 'FOLD',
  amount: 0,
  suggested: 'RAISE',
  suggestedAmount: 1300,
  verdict: 'COSTLY',
  cost: 1210,
  winPercent: 72,
  neededPercent: 25,
};

describe('coach words', () => {
  it('names the move and the hand', () => {
    expect(hintTitle(hint)).toBe('Coach: raise to 130');
    expect(hintTitle({ move: 'CALL', amount: 1500 })).toBe('Coach: call 1,500');
    expect(hintTitle({ move: 'ALL_IN', amount: 900 })).toBe('Coach: go all in');
    expect(handLine(hint)).toBe('Top pair');
    expect(handLine({ ...hint, made: 'NOTHING', draw: 'FLUSH_DRAW' })).toBe(
      'No pair, with a flush draw',
    );
    expect(handLine({ ...hint, made: 'PREFLOP', startingTopPercent: 6 })).toBe(
      'Top 6% of starting hands',
    );
    expect(handLine({ ...hint, made: 'PREFLOP', startingTopPercent: 80 })).toBe(
      'Weaker than most starting hands',
    );
  });

  it('explains why', () => {
    expect(whyText(hint)).toBe(
      'From how they bet, Nova likely holds about the best 45% of hands. Against those you win about 72 times in 100. Calling 40 to win 160 needs 25 in 100. You’re well ahead of what they likely have, so raise to get more chips in now.'.replace(
        '’',
        "'",
      ),
    );
    const two = whyText({
      ...hint,
      reads: [
        { seat: 1, name: 'Ace', topPercent: 30 },
        { seat: 2, name: 'Nova', topPercent: 60 },
      ],
    });
    expect(two).toContain('Ace likely holds about the best 30% of hands and Nova the best 60%.');
    const noReads = whyText({
      ...hint,
      reads: [],
      opponents: 3,
      callAmount: 0,
      reason: 'CHECK_BEHIND',
    });
    expect(noReads).toBe(
      "Against 3 players' likely hands you win about 72 times in 100. Not strong enough to bet for value, and checking is free.",
    );
  });

  it('says how a move went', () => {
    expect(noteTitle(note)).toBe('Costly: you folded');
    expect(noteText(note)).toBe(
      'You were winning about 72 times in 100, and the call needed 25. The coach suggested you raise to 1,300. That gave up about 1,210 chips on average.',
    );
    expect(noteTitle({ verdict: 'GOOD', played: 'RAISE' })).toBe('Good raise');
    expect(noteText({ ...note, verdict: 'GOOD', played: 'RAISE', cost: 0 })).toBe(
      "That's the move the coach suggested.",
    );
    expect(
      noteText({ ...note, verdict: 'GOOD', played: 'CALL', suggested: 'FOLD', cost: 0 }),
    ).toMatch(/A close one, so either was fine/);
    expect(noteText({ ...note, verdict: 'COULD_BE_BETTER', played: 'CALL', cost: 0 })).toMatch(
      /Not a mistake, just smaller/,
    );
    expect(
      noteText({ ...note, verdict: 'COULD_BE_BETTER', played: 'ALL_IN', amount: 1000, cost: 0 }),
    ).toBe('Bigger than this hand needs. The coach suggested you raise to 1,300.');
  });
});
