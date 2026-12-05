import type {
  PrivateTableInviteResponse,
  PrivateTableOptionsResponse,
  PrivateTableResponse,
} from '../core/api/types';

export const privateOptions: PrivateTableOptionsResponse = {
  minSeats: 2,
  maxSeats: 9,
  blinds: [
    {
      levelId: 'micro',
      smallBlind: 1,
      bigBlind: 2,
      ante: 0,
      minBuyIn: 40,
      maxBuyIn: 200,
      seats: 6,
    },
    {
      levelId: 'low',
      smallBlind: 5,
      bigBlind: 10,
      ante: 0,
      minBuyIn: 200,
      maxBuyIn: 1000,
      seats: 9,
    },
  ],
  speeds: [
    { id: 'normal', name: 'Normal', actionSeconds: 30, timeBankSeconds: 45 },
    { id: 'turbo', name: 'Turbo', actionSeconds: 15, timeBankSeconds: 20 },
    { id: 'relaxed', name: 'Relaxed', actionSeconds: 0, timeBankSeconds: 0 },
  ],
};

/** alice's own table at 5/10, three of six seated. */
export function privateTable(overrides: Partial<PrivateTableResponse> = {}): PrivateTableResponse {
  return {
    id: 7,
    name: 'Friday night',
    host: true,
    hostName: 'alice',
    hostAvatar: 'FOX',
    inviteCode: 'K7QM42',
    smallBlind: 5,
    bigBlind: 10,
    ante: 0,
    minBuyIn: 200,
    maxBuyIn: 1000,
    maxSeats: 6,
    players: 3,
    speed: 'normal',
    speedName: 'Normal',
    actionSeconds: 30,
    timeBankSeconds: 45,
    closing: false,
    ...overrides,
  };
}

/** priya's table, as her invite link shows it. */
export function invite(
  overrides: Partial<PrivateTableInviteResponse> = {},
): PrivateTableInviteResponse {
  return {
    tableId: 9,
    name: "Priya's kitchen table",
    hostName: 'priya',
    hostAvatar: 'HEART',
    smallBlind: 5,
    bigBlind: 10,
    ante: 0,
    minBuyIn: 200,
    maxBuyIn: 1000,
    maxSeats: 6,
    players: 2,
    speed: 'turbo',
    speedName: 'Turbo',
    actionSeconds: 15,
    timeBankSeconds: 20,
    member: false,
    closing: false,
    ...overrides,
  };
}
