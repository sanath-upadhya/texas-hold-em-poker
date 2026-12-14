import type {
  CoachNumberResponse,
  CoachReportResponse,
  CoachWeekResponse,
} from '../core/api/types';

const RANGES: Record<string, [number, number, number]> = {
  VPIP: [20, 30, 38],
  PFR: [15, 24, 9],
  THREE_BET: [5, 10, 3],
  AGGRESSION: [2, 3.5, 1.1],
  CBET: [55, 75, 60],
  FOLD_TO_CBET: [35, 50, 62],
  WTSD: [25, 32, 31],
  WSD: [48, 56, 44],
};

export function number(key: string, value: number | null, enough = true): CoachNumberResponse {
  const [low, high] = RANGES[key] ?? [20, 35];
  return { key, value, sample: enough ? 200 : 5, enough, low, high };
}

export function numbers(
  values: Partial<Record<string, number | null>> = {},
): CoachNumberResponse[] {
  return Object.entries(RANGES).map(([k, [, , v]]) => number(k, k in values ? values[k]! : v));
}

export function weeks(
  vpip: (number | null)[] = [],
  pfr: (number | null)[] = [],
): CoachWeekResponse[] {
  return Array.from({ length: 12 }, (_, i) => {
    const day = new Date(Date.UTC(2026, 8, 21 + i * 7)).toISOString().slice(0, 10);
    const v = vpip[i] ?? null;
    return {
      weekStart: day,
      hands: v === null ? 0 : 40,
      vpip: v,
      pfr: pfr[i] ?? null,
      bb100: null,
    };
  });
}

/** A loose, passive player with three leaks, 1,284 real hands and 300 practice hands. */
export function report(overrides: Partial<CoachReportResponse> = {}): CoachReportResponse {
  const nums = numbers();
  return {
    source: 'REAL',
    period: '90',
    hands: 1284,
    minHands: 30,
    style: 'LOOSE_PASSIVE',
    bb100: -6.2,
    numbers: nums,
    seats: [
      { key: 'EARLY', value: 33, sample: 300, enough: true, low: 12, high: 18 },
      { key: 'MIDDLE', value: 22, sample: 300, enough: true, low: 16, high: 24 },
      { key: 'LATE', value: 40, sample: 300, enough: true, low: 28, high: 45 },
      { key: 'BLINDS', value: 30, sample: 300, enough: true, low: 20, high: 35 },
    ],
    leaks: [
      {
        code: 'CALLS_MORE_THAN_RAISES',
        numbers: [nums[0], nums[1]],
        examples: [
          {
            handId: -91,
            practice: true,
            playedAt: '2026-12-10T12:00:00Z',
            cards: ['Kd', '7s'],
            position: 'EARLY',
            foldedOn: 'TURN',
            showdown: false,
            net: -140,
          },
        ],
      },
      { code: 'GIVES_UP_ON_FLOP', numbers: [nums[5]], examples: [] },
    ],
    strengths: ['WTSD'],
    compare: {
      real: { hands: 1284, bb100: -6.2, numbers: nums },
      practice: { hands: 300, bb100: 8.4, numbers: numbers({ VPIP: 27, PFR: 17 }) },
    },
    trend: weeks(
      [46, 45, 44, null, 42, 41, 41, 40, 39, 38, 37, 36],
      [5, 5, 6, null, 7, 7, 8, 8, 9, 10, 11, 12],
    ),
    ...overrides,
  };
}
