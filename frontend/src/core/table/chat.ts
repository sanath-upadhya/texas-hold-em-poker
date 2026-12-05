import type { Avatar, SeatResponse } from '../api/types';
import type { ChatMessage, ServerMessage } from './messages';

/** A line in the chat: something a player wrote, or a grey dealer line (joins and leaves). */
export type ChatLine =
  | {
      kind: 'message';
      id: number;
      username: string;
      avatar: Avatar | null;
      text: string;
      sentAt: string;
      /** When it arrived here (ms), for live messages; history has none (no speech bubble). */
      receivedAt: number | null;
    }
  | { kind: 'dealer'; id: string; text: string; at: number };

export interface ChatState {
  lines: ChatLine[];
  /** From the server's chatHistory; null until it arrives. */
  maxLength: number | null;
}

/** The most lines kept in memory for one table. */
export const MAX_LINES = 200;

/** How long a speech bubble stays over a seat. */
export const BUBBLE_MS = 6000;

export const emptyChat: ChatState = { lines: [], maxLength: null };

function toLine(m: ChatMessage, receivedAt: number | null): ChatLine {
  return {
    kind: 'message',
    id: m.id,
    username: m.username,
    avatar: m.avatar,
    text: m.text,
    sentAt: m.sentAt,
    receivedAt,
  };
}

function trim(lines: ChatLine[]): ChatLine[] {
  return lines.length > MAX_LINES ? lines.slice(lines.length - MAX_LINES) : lines;
}

/** Applies a chat message from the table socket; anything else leaves the chat as it is. */
export function reduceChat(chat: ChatState, message: ServerMessage, now: number): ChatState {
  if (message.type === 'chatHistory') {
    // After a reconnect the history repeats what we have: keep the dealer lines, swap the rest.
    const known = new Set(message.messages.map((m) => m.id));
    const kept = chat.lines.filter((l) => l.kind === 'dealer' || !known.has(l.id));
    const history = message.messages.map((m) => toLine(m, null));
    const merged = [...history, ...kept].sort((a, b) => lineTime(a) - lineTime(b));
    return { lines: trim(merged), maxLength: message.maxLength };
  }
  if (message.type === 'chat') {
    if (chat.lines.some((l) => l.kind === 'message' && l.id === message.message.id)) return chat;
    return { ...chat, lines: trim([...chat.lines, toLine(message.message, now)]) };
  }
  return chat;
}

function lineTime(line: ChatLine): number {
  return line.kind === 'dealer' ? line.at : Date.parse(line.sentAt);
}

/** Dealer lines for players who sat down or left between two states of the table. */
export function seatChanges(
  before: SeatResponse[] | undefined,
  after: SeatResponse[],
  now: number,
): ChatLine[] {
  if (!before) return [];
  const was = new Set(before.map((s) => s.playerId));
  const is = new Set(after.map((s) => s.playerId));
  const joined = after
    .filter((s) => !was.has(s.playerId))
    .map((s) => ({ name: s.name, text: `${s.name} joined the table` }));
  const left = before
    .filter((s) => !is.has(s.playerId))
    .map((s) => ({ name: s.name, text: `${s.name} left the table` }));
  return [...joined, ...left].map((c, i) => ({
    kind: 'dealer',
    id: `${now}-${i}-${c.text}`,
    text: c.text,
    at: now,
  }));
}

/** Adds dealer lines to the chat. */
export function addDealerLines(chat: ChatState, lines: ChatLine[]): ChatState {
  return lines.length === 0 ? chat : { ...chat, lines: trim([...chat.lines, ...lines]) };
}

/** Lower-cased names, for matching mutes whatever the case. */
export function mutedSet(usernames: string[]): Set<string> {
  return new Set(usernames.map((u) => u.toLowerCase()));
}

export function isMuted(muted: Set<string>, username: string): boolean {
  return muted.has(username.toLowerCase());
}

/** For each player, the text of their latest live message if it's still bubble-fresh at `now`. */
export function bubbles(chat: ChatState, muted: Set<string>, now: number): Map<string, string> {
  const out = new Map<string, string>();
  for (const line of chat.lines) {
    if (line.kind !== 'message' || line.receivedAt === null) continue;
    if (now - line.receivedAt > BUBBLE_MS || isMuted(muted, line.username)) continue;
    out.set(line.username, line.text);
  }
  return out;
}

/** Live messages that arrived after `seenAt` (ms), not counting muted players or your own. */
export function unreadCount(
  chat: ChatState,
  seenAt: number,
  muted: Set<string>,
  me: string | undefined,
): number {
  return chat.lines.filter(
    (l) =>
      l.kind === 'message' &&
      l.receivedAt !== null &&
      l.receivedAt > seenAt &&
      l.username !== me &&
      !isMuted(muted, l.username),
  ).length;
}
