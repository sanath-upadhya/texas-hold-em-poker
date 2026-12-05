import { describe, expect, it } from 'vitest';
import { periodFromParam, periodPhrase, resetText } from './leaderboard';

describe('leaderboard words', () => {
  it('reads the period from the URL, defaulting to this week', () => {
    expect(periodFromParam('month')).toBe('MONTH');
    expect(periodFromParam('ALL')).toBe('ALL');
    expect(periodFromParam(null)).toBe('WEEK');
    expect(periodFromParam('year')).toBe('WEEK');
  });

  it('names the period in a sentence', () => {
    expect(periodPhrase('WEEK')).toBe('this week');
    expect(periodPhrase('ALL')).toBe('of all time');
  });

  it('says when the board starts over, in local time', () => {
    expect(resetText('2026-12-07T00:00:00Z', 'America/New_York')).toBe(
      'Starts over Sunday, Dec 6, 7:00 PM',
    );
    expect(resetText(null)).toBe('Every hand since the tables opened');
  });
});
