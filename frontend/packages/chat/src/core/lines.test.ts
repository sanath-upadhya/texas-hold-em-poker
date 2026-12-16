import { describe, expect, it } from 'vitest';
import {
  BUBBLE_MS,
  bubbles,
  emptyChat,
  mutedSet,
  notice,
  timeAgo,
  unreadCount,
  withHistory,
  withMessage,
  withNotices,
} from './lines.ts';
import type { ChatMessage } from './types.ts';

const msg = (id: number, username: string, text: string, sentAt = `2026-12-05T18:0${id}:00Z`) =>
  ({ id, username, avatar: 'OWL', text, sentAt }) satisfies ChatMessage;

describe('chat state', () => {
  it('takes the history, then live messages once each', () => {
    let chat = withHistory(emptyChat, [msg(1, 'bob', 'hi')], 200);
    expect(chat.maxLength).toBe(200);
    chat = withMessage(chat, msg(2, 'carol', 'hey'), 2000);
    chat = withMessage(chat, msg(2, 'carol', 'hey'), 2500);
    expect(chat.lines.map((l) => l.kind === 'message' && l.text)).toEqual(['hi', 'hey']);
    expect(chat.lines[0]).toMatchObject({ receivedAt: null }); // history: no bubble
    expect(chat.lines[1]).toMatchObject({ receivedAt: 2000 });
  });

  it('keeps notices and new messages when the history comes again after a reconnect', () => {
    let chat = withHistory(emptyChat, [msg(1, 'bob', 'hi')], 200);
    chat = withNotices(chat, [notice('carol joined', Date.parse('2026-12-05T18:01:30Z'))]);
    chat = withHistory(chat, [msg(1, 'bob', 'hi'), msg(2, 'carol', 'hello')], 200);
    expect(chat.lines.map((l) => l.text)).toEqual(['hi', 'carol joined', 'hello']);
  });

  it('keeps at most 200 lines', () => {
    let chat = emptyChat;
    for (let i = 0; i < 205; i++) chat = withMessage(chat, { ...msg(1, 'bob', `m${i}`), id: i }, i);
    expect(chat.lines).toHaveLength(200);
    expect(chat.lines[0]).toMatchObject({ text: 'm5' });
  });

  it('shows a bubble for a fresh live message, not for muted players', () => {
    let chat = withMessage(emptyChat, msg(1, 'bob', 'gg'), 1000);
    chat = withMessage(chat, msg(2, 'Carol', 'ty'), 1000);
    const muted = mutedSet(['carol']);
    expect([...bubbles(chat, muted, 1000 + BUBBLE_MS)]).toEqual([['bob', 'gg']]);
    expect(bubbles(chat, muted, 1001 + BUBBLE_MS).size).toBe(0);
  });

  it('counts unread messages from others that are not muted', () => {
    let chat = withMessage(emptyChat, msg(1, 'bob', 'a'), 100);
    chat = withMessage(chat, msg(2, 'alice', 'b'), 200);
    chat = withMessage(chat, msg(3, 'carol', 'c'), 300);
    chat = withMessage(chat, msg(4, 'bob', 'd'), 400);
    expect(unreadCount(chat, 150, mutedSet(['carol']), 'alice')).toBe(1);
    expect(unreadCount(chat, 0, mutedSet([]), 'alice')).toBe(3);
  });

  it('says how long ago', () => {
    const now = Date.parse('2026-12-05T18:00:00Z');
    expect(timeAgo('2026-12-05T17:59:30Z', now)).toBe('just now');
    expect(timeAgo('2026-12-05T17:55:00Z', now)).toBe('5 min ago');
    expect(timeAgo('2026-12-05T15:00:00Z', now)).toBe('3 h ago');
    expect(timeAgo('2026-12-04T17:00:00Z', now)).toBe('1 day ago');
  });
});
