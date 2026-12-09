import { describe, expect, it } from 'vitest';
import { hasSeen, nextStep, TOURS, tourForPath, type TourStep } from './tours';

const lobby = TOURS.lobby!;
const step = (title: string) => lobby.steps.find((s) => s.title === title)!;

describe('tours', () => {
  it('finds the tour of a page', () => {
    expect(tourForPath('/lobby')?.id).toBe('lobby');
    expect(tourForPath('/history')?.id).toBe('history');
    expect(tourForPath('/tables/12')?.id).toBe('table');
    // Practice tables have negative ids.
    expect(tourForPath('/tables/-3')?.id).toBe('table');
    expect(tourForPath('/history/hands/5')).toBeUndefined();
    expect(tourForPath('/rules')).toBeUndefined();
  });

  it('counts a tour as seen only when the server says so', () => {
    expect(hasSeen({ toursSeen: ['lobby'] }, 'lobby')).toBe(true);
    expect(hasSeen({ toursSeen: [] }, 'lobby')).toBe(false);
    // Not knowing never starts a tour by itself.
    expect(hasSeen({}, 'lobby')).toBe(true);
    expect(hasSeen(null, 'lobby')).toBe(true);
  });

  it('skips steps whose element is not on the page', () => {
    const steps = ['a', 'b', 'c', 'd'].map((t) => ({ targets: [t], title: t, body: () => '' }));
    const onPage = (s: TourStep) => s.targets[0] !== 'b';

    expect(nextStep(steps, -1, 1, onPage)).toBe(0);
    expect(nextStep(steps, 0, 1, onPage)).toBe(2);
    expect(nextStep(steps, 2, -1, onPage)).toBe(0);
    expect(nextStep(steps, 3, 1, onPage)).toBe(-1);
    expect(nextStep(steps, 0, -1, onPage)).toBe(-1);
  });

  it('words the lobby tour with live values', () => {
    const values = {
      balance: 48_200,
      topUp: { threshold: 1_000, topUpTo: 10_000 },
      level: { smallBlind: 5, bigBlind: 10, maxBuyIn: 1_000 },
      wide: true,
    };

    expect(lobby.welcome!.body(values)).toContain('You have 48,200 play chips');
    expect(step('Your chips').body(values)).toContain(
      'Below 1,000 in all, you can top back up to 10,000',
    );
    expect(step('Play').body(values)).toContain('blinds 5/10, buying in with 1,000');
  });

  it('words the table tour for watchers and practice tables', () => {
    const table = TOURS.table!;
    const felt = table.steps.find((s) => s.title === 'The table')!;
    const leaving = table.steps.find((s) => s.title === 'Leaving')!;

    expect(felt.body({ wide: true, table: { seated: false, practice: false } })).toContain(
      'Tap an empty seat',
    );
    expect(felt.body({ wide: true, table: { seated: true, practice: false } })).not.toContain(
      'Tap an empty seat',
    );
    expect(leaving.body({ wide: true, table: { seated: true, practice: true } })).toContain(
      'practice page',
    );
  });

  it('leaves out values that have not loaded', () => {
    const values = { wide: false };

    expect(lobby.welcome!.body(values)).toContain('You have free play chips');
    expect(step('Your chips').body(values)).not.toMatch(/\d/);
    expect(step('Play').body(values)).not.toMatch(/\d/);
    expect(step('Need this again?').body(values)).toContain('profile');
  });
});
