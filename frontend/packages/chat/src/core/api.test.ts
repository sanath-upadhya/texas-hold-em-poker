import { describe, expect, it, vi } from 'vitest';
import { createChatMutesApi } from './api.ts';

describe('mutes api', () => {
  it('calls chat-starter paths', async () => {
    const fetchJson = vi.fn().mockResolvedValue([]);
    const api = createChatMutesApi(fetchJson as never);
    await api.list();
    await api.search('b o');
    await api.mute('ann marie');
    await api.unmute('bob');
    expect(fetchJson.mock.calls).toEqual([
      ['/api/chat/mutes'],
      ['/api/chat/mutes/search?q=b%20o'],
      ['/api/chat/mutes/ann%20marie', { method: 'PUT' }],
      ['/api/chat/mutes/bob', { method: 'DELETE' }],
    ]);
  });
});
