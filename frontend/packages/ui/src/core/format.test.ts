import { describe, expect, it } from 'vitest';
import { formatChips, formatCountdown } from './format.ts';

describe('format', () => {
  it('groups chip amounts', () => {
    expect(formatChips(1234567)).toBe('1,234,567');
  });

  it('shows a countdown as minutes and seconds, never below zero', () => {
    expect(formatCountdown(125_000)).toBe('2:05');
    expect(formatCountdown(-5)).toBe('0:00');
  });
});
