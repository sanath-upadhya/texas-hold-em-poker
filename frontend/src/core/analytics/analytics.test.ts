import { describe, expect, it } from 'vitest';
import { axisMax, dayLabel, isStaff, labelEvery, rangeFromParam, roleLabel } from './analytics';

describe('analytics helpers', () => {
  it('reads the range from the URL, defaulting to 30 days', () => {
    expect(rangeFromParam('7')).toBe(7);
    expect(rangeFromParam('90')).toBe(90);
    expect(rangeFromParam('10')).toBe(30);
    expect(rangeFromParam(null)).toBe(30);
  });

  it('knows who is staff', () => {
    expect(isStaff('ADMIN')).toBe(true);
    expect(isStaff('ANALYTICS')).toBe(true);
    expect(isStaff('PLAYER')).toBe(false);
    expect(isStaff(undefined)).toBe(false);
    expect(roleLabel('ANALYTICS')).toBe('Analytics');
  });

  it('labels a day without moving it to another time zone', () => {
    expect(dayLabel('2026-12-05')).toBe('Dec 5');
    expect(dayLabel('2026-01-01')).toBe('Jan 1');
  });

  it('rounds the axis up to a round number', () => {
    expect(axisMax(0)).toBe(4);
    expect(axisMax(3)).toBe(4);
    expect(axisMax(23)).toBe(30);
    expect(axisMax(140)).toBe(200);
    expect(axisMax(3_100)).toBe(4_000);
    expect(axisMax(5_000)).toBe(5_000);
  });

  it('spaces the day labels out', () => {
    expect(labelEvery(7, 7)).toBe(1);
    expect(labelEvery(30, 6)).toBe(5);
    expect(labelEvery(90, 4)).toBe(23);
  });
});
