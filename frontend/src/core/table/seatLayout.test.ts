import { describe, expect, it } from 'vitest';
import { seatPositions } from './seatLayout';

describe('seatPositions', () => {
  it('puts the given seat at the bottom and the next one clockwise (to its left)', () => {
    const [s0, s1, s2, s3] = seatPositions(4, 1, { x: 40, y: 40 });
    expect(s1).toMatchObject({ x: 50, y: 90 });
    expect(s2).toMatchObject({ x: 10, y: 50 });
    expect(s3).toMatchObject({ x: 50, y: 10 });
    expect(s0).toMatchObject({ x: 90, y: 50 });
  });
});
