import type {
  PracticeOptionsResponse,
  SeatResponse,
  StakeLevelResponse,
  TableSpeedResponse,
  TableStateResponse,
  TableSummaryResponse,
} from '../core/api/types';

export const pennyLane: TableSummaryResponse = {
  id: 1,
  name: 'Penny Lane',
  smallBlind: 1,
  bigBlind: 2,
  ante: 0,
  minBuyIn: 40,
  maxBuyIn: 200,
  maxSeats: 6,
  players: 1,
  speed: 'normal',
  actionSeconds: 30,
  timeBankSeconds: 45,
};

export const speeds: TableSpeedResponse[] = [
  { id: 'normal', name: 'Normal', actionSeconds: 30, timeBankSeconds: 45 },
  { id: 'turbo', name: 'Turbo', actionSeconds: 15, timeBankSeconds: 20 },
];

/** The 1/2 stake level with the given tables (Penny Lane by default). */
export function microLevel(tables: TableSummaryResponse[] = [pennyLane]): StakeLevelResponse {
  return {
    id: 'micro',
    name: 'Penny Lane',
    smallBlind: 1,
    bigBlind: 2,
    ante: 0,
    minBuyIn: 40,
    maxBuyIn: 200,
    seats: 6,
    tables,
  };
}

export function seat(overrides: Partial<SeatResponse> = {}): SeatResponse {
  return {
    seat: 0,
    playerId: 'p0',
    name: 'bob',
    avatar: 'OWL',
    stack: 200,
    sittingOut: false,
    status: 'NOT_IN_HAND',
    streetBet: 0,
    holeCards: [],
    ...overrides,
  };
}

const notYourTurn = {
  yourTurn: false,
  canCheck: false,
  callAmount: 0,
  canRaise: false,
  minRaiseTo: 0,
  maxRaiseTo: 0,
};

/** Penny Lane between hands with bob in seat 0. */
export function tableState(overrides: Partial<TableStateResponse> = {}): TableStateResponse {
  return {
    tableId: 1,
    name: 'Penny Lane',
    smallBlind: 1,
    bigBlind: 2,
    maxSeats: 6,
    handNumber: 0,
    buttonSeat: 0,
    street: 'WAITING',
    board: [],
    potTotal: 0,
    currentBet: 0,
    toActSeat: -1,
    yourSeat: -1,
    seats: [seat()],
    legalActions: notYourTurn,
    actionClock: { seat: -1, actionMsLeft: 0, timeBankMsLeft: 0 },
    speed: 'normal',
    speedName: 'Normal',
    actionSeconds: 30,
    timeBankSeconds: 45,
    canShowCards: false,
    practice: false,
    privateTable: false,
    coach: null,
    ...overrides,
  };
}

/**
 * Pre-flop heads-up: alice (seat 2, the viewer, small blind on the button) to act facing the big
 * blind of bob (seat 0).
 */
export function aliceToAct(overrides: Partial<TableStateResponse> = {}): TableStateResponse {
  return tableState({
    handNumber: 1,
    buttonSeat: 2,
    street: 'PRE_FLOP',
    potTotal: 3,
    currentBet: 2,
    toActSeat: 2,
    yourSeat: 2,
    seats: [
      seat({ status: 'ACTIVE', stack: 198, streetBet: 2 }),
      seat({
        seat: 2,
        playerId: 'alice-id',
        name: 'alice',
        avatar: 'FOX',
        stack: 199,
        status: 'ACTIVE',
        streetBet: 1,
        holeCards: ['As', 'Kd'],
      }),
    ],
    legalActions: {
      yourTurn: true,
      canCheck: false,
      callAmount: 1,
      canRaise: true,
      minRaiseTo: 4,
      maxRaiseTo: 200,
    },
    actionClock: { seat: 2, actionMsLeft: 30_000, timeBankMsLeft: 45_000 },
    ...overrides,
  });
}

export const practiceOptions: PracticeOptionsResponse = {
  maxBots: 8,
  startingBigBlinds: 100,
  difficulties: [
    { id: 'EASY', name: 'Easy', available: true },
    { id: 'MEDIUM', name: 'Medium', available: true },
    { id: 'HARD', name: 'Hard', available: true },
  ],
  blinds: [
    { levelId: 'micro', smallBlind: 1, bigBlind: 2 },
    { levelId: 'low', smallBlind: 5, bigBlind: 10 },
    { levelId: 'high', smallBlind: 50, bigBlind: 100 },
  ],
  speeds: [
    { id: 'normal', name: 'Normal', actionSeconds: 30, timeBankSeconds: 45 },
    { id: 'turbo', name: 'Turbo', actionSeconds: 15, timeBankSeconds: 20 },
    { id: 'relaxed', name: 'Relaxed', actionSeconds: 0, timeBankSeconds: 0 },
  ],
};

/** A practice table at 5/10 on the Relaxed clock: the viewer (alice, seat 0) and two bots. */
export function practiceState(overrides: Partial<TableStateResponse> = {}): TableStateResponse {
  return tableState({
    tableId: -7,
    name: 'Practice · 2 bots',
    smallBlind: 5,
    bigBlind: 10,
    maxSeats: 3,
    yourSeat: 0,
    practice: true,
    speed: 'relaxed',
    speedName: 'Relaxed',
    actionSeconds: 0,
    timeBankSeconds: 0,
    seats: [
      seat({ seat: 0, playerId: 'alice-id', name: 'alice', avatar: 'FOX', stack: 1000 }),
      seat({ seat: 1, playerId: 'bot-0', name: 'Ace', avatar: 'SHARK', stack: 1000 }),
      seat({ seat: 2, playerId: 'bot-1', name: 'Nova', avatar: 'FOX', stack: 1000 }),
    ],
    ...overrides,
  });
}
