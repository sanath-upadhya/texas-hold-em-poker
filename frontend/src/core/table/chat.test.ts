import { describe, expect, it } from 'vitest';
import { seat } from '../../test/tableFixtures';
import {
  BUBBLE_MS,
  addDealerLines,
  bubbles,
  emptyChat,
  mutedSet,
  reduceChat,
  seatChanges,
  unreadCount,
} from './chat';
import type { ChatMessage } from './messages';

const msg = (id: number, username: string, text: string, sentAt = `2026-12-05T18:0${id}:00Z`) =>
  ({ id, tableId: 1, username, avatar: 'OWL', text, sentAt }) satisfies ChatMessage;

describe('table chat state', () => {
  it('takes the history, then live messages once each', () => {
    let chat = reduceChat(
      emptyChat,
      { type: 'chatHistory', tableId: 1, maxLength: 200, messages: [msg(1, 'bob', 'hi')] },
      1000,
    );
    expect(chat.maxLength).toBe(200);
    chat = reduceChat(chat, { type: 'chat', tableId: 1, message: msg(2, 'carol', 'hey') }, 2000);
    chat = reduceChat(chat, { type: 'chat', tableId: 1, message: msg(2, 'carol', 'hey') }, 2500);
    expect(chat.lines.map((l) => l.kind === 'message' && l.text)).toEqual(['hi', 'hey']);
    expect(chat.lines[0]).toMatchObject({ receivedAt: null }); // history: no bubble
    expect(chat.lines[1]).toMatchObject({ receivedAt: 2000 });
  });

  it('keeps dealer lines and new messages when the history comes again after a reconnect', () => {
    let chat = reduceChat(
      emptyChat,
      { type: 'chatHistory', tableId: 1, maxLength: 200, messages: [msg(1, 'bob', 'hi')] },
      0,
    );
    chat = addDealerLines(chat, [
      {
        kind: 'dealer',
        id: 'd1',
        text: 'carol joined the table',
        at: Date.parse('2026-12-05T18:01:30Z'),
      },
    ]);
    chat = reduceChat(
      chat,
      {
        type: 'chatHistory',
        tableId: 1,
        maxLength: 200,
        messages: [msg(1, 'bob', 'hi'), msg(2, 'carol', 'hello')],
      },
      0,
    );
    expect(chat.lines.map((l) => l.text)).toEqual(['hi', 'carol joined the table', 'hello']);
  });

  it('names who sat down and who left', () => {
    const before = [seat({ playerId: 'b', name: 'bob' })];
    const after = [seat({ playerId: 'c', name: 'carol', seat: 1 })];
    expect(seatChanges(undefined, after, 5)).toEqual([]); // the first state isn't news
    expect(seatChanges(before, after, 5).map((l) => l.text)).toEqual([
      'carol joined the table',
      'bob left the table',
    ]);
  });

  it('shows a bubble for a fresh live message, not for muted players', () => {
    let chat = reduceChat(
      emptyChat,
      { type: 'chat', tableId: 1, message: msg(1, 'bob', 'gg') },
      1000,
    );
    chat = reduceChat(chat, { type: 'chat', tableId: 1, message: msg(2, 'Carol', 'ty') }, 1000);
    const muted = mutedSet(['carol']);
    expect([...bubbles(chat, muted, 1000 + BUBBLE_MS)]).toEqual([['bob', 'gg']]);
    expect(bubbles(chat, muted, 1001 + BUBBLE_MS).size).toBe(0);
  });

  it('counts unread messages from others that are not muted', () => {
    let chat = reduceChat(
      emptyChat,
      { type: 'chat', tableId: 1, message: msg(1, 'bob', 'a') },
      100,
    );
    chat = reduceChat(chat, { type: 'chat', tableId: 1, message: msg(2, 'alice', 'b') }, 200);
    chat = reduceChat(chat, { type: 'chat', tableId: 1, message: msg(3, 'carol', 'c') }, 300);
    chat = reduceChat(chat, { type: 'chat', tableId: 1, message: msg(4, 'bob', 'd') }, 400);
    expect(unreadCount(chat, 150, mutedSet(['carol']), 'alice')).toBe(1);
    expect(unreadCount(chat, 0, mutedSet([]), 'alice')).toBe(3);
  });
});
