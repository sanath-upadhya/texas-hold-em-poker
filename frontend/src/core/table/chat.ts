import {
  notice,
  withHistory,
  withMessage,
  type ChatLine,
  type ChatState,
} from '@sanath-upadhya/chat/core';
import type { SeatResponse } from '../api/types';
import type { ServerMessage } from './messages';

// Table chat runs on @sanath-upadhya/chat: its chat state, bubbles and unread count, fed by the
// table socket's chat messages; joins and leaves become grey notice lines.

/** Applies a chat message from the table socket; anything else leaves the chat as it is. */
export function reduceChat(chat: ChatState, message: ServerMessage, now: number): ChatState {
  if (message.type === 'chatHistory') return withHistory(chat, message.messages, message.maxLength);
  if (message.type === 'chat') return withMessage(chat, message.message, now);
  return chat;
}

/** Notice lines for players who sat down or left between two states of the table. */
export function seatChanges(
  before: SeatResponse[] | undefined,
  after: SeatResponse[],
  now: number,
): ChatLine[] {
  if (!before) return [];
  const was = new Set(before.map((s) => s.playerId));
  const is = new Set(after.map((s) => s.playerId));
  const joined = after.filter((s) => !was.has(s.playerId)).map((s) => `${s.name} joined the table`);
  const left = before.filter((s) => !is.has(s.playerId)).map((s) => `${s.name} left the table`);
  return [...joined, ...left].map((text, i) => notice(text, now, i));
}
