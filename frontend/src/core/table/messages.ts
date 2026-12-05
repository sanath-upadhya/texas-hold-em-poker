import type { Avatar, TableStateResponse } from '../api/types';

/**
 * What the table WebSocket (`/ws`) sends. `state` is always complete, so a client that missed
 * messages only needs the latest one; `events` say what just happened (for labels and results).
 */
export type ServerMessage =
  | { type: 'state'; tableId: number; state: TableStateResponse; events: TableEvent[] }
  | { type: 'error'; tableId?: number; commandId?: string; message: string }
  | { type: 'pong' }
  /** After subscribing (not at practice tables): the latest chat, oldest first. */
  | { type: 'chatHistory'; tableId: number; maxLength: number; messages: ChatMessage[] }
  /** Someone at the table chatted. */
  | { type: 'chat'; tableId: number; message: ChatMessage };

/** One line of table chat. `avatar` is null for a deleted account ("Deleted player"). */
export interface ChatMessage {
  id: number;
  tableId: number;
  username: string;
  avatar: Avatar | null;
  text: string;
  sentAt: string;
}

export type ActionName = 'FOLD' | 'CHECK' | 'CALL' | 'BET' | 'RAISE' | 'ALL_IN';

/** The events the UI uses; others arrive too and are ignored. */
export type TableEvent =
  | { type: 'HandStarted'; handNumber: number; buttonSeat: number }
  | { type: 'ForcedBetPosted'; seat: number; bet: string; amount: number; allIn: boolean }
  | {
      type: 'ActionTaken';
      seat: number;
      action: ActionName;
      added: number;
      streetBet: number;
      stack: number;
    }
  | { type: 'StreetDealt'; street: string; cards: string[]; board: string[] }
  | { type: 'HandShown'; seat: number; cards: string[]; rank: string; bestFive: string[] }
  /** A player at showdown threw away a hand that couldn't win; the cards stay hidden. */
  | { type: 'HandMucked'; seat: number }
  /** After the hand, a player showed the cards they had kept hidden (no rank without a flop). */
  | { type: 'CardsShown'; handNumber: number; seat: number; cards: string[]; rank: string | null }
  | {
      type: 'PotAwarded';
      potIndex: number;
      amount: number;
      eligibleSeats: number[];
      winnings: Record<string, number>;
    }
  | { type: 'HandEnded'; handNumber: number }
  | { type: 'Other' };

export type ClientMessage =
  | { type: 'subscribe'; tableId: number }
  | { type: 'unsubscribe'; tableId: number }
  | { type: 'chat'; tableId: number; commandId: string; text: string }
  | { type: 'ping' };
