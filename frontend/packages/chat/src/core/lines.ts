import type { ChatLine, ChatMessage, ChatState } from './types.ts';

/** The most lines kept in memory for one room. */
export const MAX_LINES = 200;

/** How long a speech bubble stays up. */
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

function lineTime(line: ChatLine): number {
  return line.kind === 'notice' ? line.at : Date.parse(line.sentAt);
}

/**
 * The room's recent messages (chat-starter's `Chat.recent`), e.g. on opening it. After a
 * reconnect they repeat what you have: notices are kept, the rest is swapped.
 */
export function withHistory(
  chat: ChatState,
  messages: ChatMessage[],
  maxLength: number,
): ChatState {
  const known = new Set(messages.map((m) => m.id));
  const kept = chat.lines.filter((l) => l.kind === 'notice' || !known.has(l.id));
  const history = messages.map((m) => toLine(m, null));
  const merged = [...history, ...kept].sort((a, b) => lineTime(a) - lineTime(b));
  return { lines: trim(merged), maxLength };
}

/** A live message that just arrived (`now` in ms, for its speech bubble); repeats are ignored. */
export function withMessage(chat: ChatState, message: ChatMessage, now: number): ChatState {
  if (chat.lines.some((l) => l.kind === 'message' && l.id === message.id)) return chat;
  return { ...chat, lines: trim([...chat.lines, toLine(message, now)]) };
}

/** A grey notice line, such as "Ann joined the table". */
export function notice(text: string, at: number, key: string | number = 0): ChatLine {
  return { kind: 'notice', id: `${at}-${key}-${text}`, text, at };
}

/** Adds notice lines to the chat. */
export function withNotices(chat: ChatState, lines: ChatLine[]): ChatState {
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

/** "just now", "5 min ago", "3 h ago" or "2 days ago". */
export function timeAgo(iso: string, now: number = Date.now()): string {
  const minutes = Math.max(0, Math.floor((now - Date.parse(iso)) / 60_000));
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h ago`;
  const days = Math.floor(hours / 24);
  return days === 1 ? '1 day ago' : `${days} days ago`;
}
