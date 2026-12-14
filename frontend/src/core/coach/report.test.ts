import { describe, expect, it } from 'vitest';
import { number, numbers, report, weeks } from '../../test/coachFixtures';
import {
  compareSummary,
  exampleText,
  formatBb100,
  formatValue,
  leakText,
  numbersSummary,
  seatsSummary,
  strengthText,
  trendSummary,
  weekLabel,
} from './report';

describe('Coach words', () => {
  it('formats values, ranges and results', () => {
    expect(formatValue(37.6)).toBe('38%');
    expect(formatValue(1.14, 'x')).toBe('1.1');
    expect(formatValue(null)).toBe('–');
    expect(formatBb100(8.4)).toBe('+8.4');
    expect(formatBb100(-6.25)).toBe('−6.3');
    expect(formatBb100(null)).toBe('–');
  });

  it('puts the player’s own numbers in each leak', () => {
    const leak = report().leaks[0];
    expect(leakText(leak).you).toBe('You play 38% of hands but raise only 9%');
    expect(
      leakText({ code: 'GIVES_UP_ON_FLOP', numbers: [number('FOLD_TO_CBET', 62)], examples: [] })
        .aim,
    ).toBe('Aim: 35–50%');
    expect(
      leakText({ code: 'PASSIVE_AFTER_FLOP', numbers: [number('AGGRESSION', 1.1)], examples: [] })
        .you,
    ).toBe('You bet or raise 1.1 times for every call');
    expect(leakText({ code: 'NEW_ONE', numbers: [], examples: [] }).title).toBe(
      'Something to work on',
    );
  });

  it('describes example hands', () => {
    expect(exampleText(report().leaks[0].examples[0])).toBe('Early seat · folded on the turn');
    expect(
      exampleText({ ...report().leaks[0].examples[0], foldedOn: null, showdown: true, net: -300 }),
    ).toBe('Early seat · lost at showdown');
  });

  it('sums up each section in one line', () => {
    expect(numbersSummary(numbers())).toBe('6 of 8 outside the usual winning range');
    expect(numbersSummary(numbers().map((n) => ({ ...n, enough: false })))).toBe(
      'Not enough hands for these yet',
    );
    expect(seatsSummary(report().seats)).toBe('Too many hands from the early seats');
    expect(seatsSummary(report().seats.map((st) => ({ ...st, value: st.high + 5 })))).toBe(
      'Too many hands from the early, middle, late and blind seats',
    );
    expect(compareSummary(report())).toBe('You play 11 more hands in 100 at real tables');
    expect(
      compareSummary(
        report({
          compare: { ...report().compare, practice: { hands: 0, bb100: null, numbers: numbers() } },
        }),
      ),
    ).toBe('No practice hands in this period yet');
    expect(strengthText(report())).toBe(
      'Going to showdown (31%) is right where winning players are.',
    );
  });

  it('reads the trend', () => {
    expect(trendSummary(report().trend)).toMatch(/moving the right way/);
    expect(trendSummary(weeks([30, 35], [10, 8]))).toBe(
      'Hands you play went from 30% to 35%, hands you raise from 10% to 8%.',
    );
    expect(trendSummary(weeks([30]))).toMatch(/few weeks/);
    expect(weekLabel('2026-12-07')).toBe('Dec 7');
  });
});
