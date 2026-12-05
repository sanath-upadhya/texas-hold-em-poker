import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import {
  alice,
  chatMutes,
  json,
  mockFetch,
  renderApp,
  validSession,
  withLobby,
} from '../../test/helpers';

const ago = (min: number) => new Date(Date.now() - min * 60_000).toISOString();

function server() {
  const calls: { url: string; method: string; body: unknown }[] = [];
  let me = { ...alice };
  mockFetch(
    withLobby((url, init) => {
      const method = init.method ?? 'GET';
      const body = init.body ? JSON.parse(String(init.body)) : undefined;
      calls.push({ url, method, body });
      if (url === '/api/users/me/table-chat') {
        me = { ...me, showTableChat: body.showTableChat };
        return json(200, me);
      }
      if (url.startsWith('/api/chat/mutes/search'))
        return json(200, [
          { username: 'lucky_lou', avatar: 'CLUB', muted: false },
          { username: 'luna', avatar: 'CAT', muted: false },
        ]);
      if (url === '/api/chat/mutes/marco' && method === 'DELETE') return json(200, []);
      if (url === '/api/chat/mutes/lucky_lou' && method === 'PUT')
        return json(200, [
          { username: 'lucky_lou', avatar: 'CLUB', mutedAt: ago(0) },
          { username: 'marco', avatar: 'DIAMOND', mutedAt: ago(60 * 48) },
        ]);
      if (url === '/api/friends')
        return json(200, { pollSeconds: 30, friends: [], received: [], sent: [] });
      return json(200, me);
    }),
  );
  chatMutes.list = [{ username: 'marco', avatar: 'DIAMOND', mutedAt: ago(60 * 48) }];
  return calls;
}

describe('profile table chat card', () => {
  it('lists muted players and unmutes one', async () => {
    const calls = server();
    const { user } = renderApp('/profile', validSession());
    const card = await screen.findByRole('region', { name: 'Table chat' });
    const list = await within(card).findByRole('list', { name: 'Muted players' });
    expect(list).toHaveTextContent('marco');
    expect(list).toHaveTextContent('Muted 2 days ago');
    await user.click(within(list).getByRole('button', { name: 'Unmute marco' }));
    expect(calls).toContainEqual({
      url: '/api/chat/mutes/marco',
      method: 'DELETE',
      body: undefined,
    });
    expect(await within(card).findByText(/You haven't muted anyone/)).toBeInTheDocument();
  });

  it('mutes a player found by username', async () => {
    const calls = server();
    const { user } = renderApp('/profile', validSession());
    const card = await screen.findByRole('region', { name: 'Table chat' });
    await user.click(within(card).getByRole('button', { name: 'Mute a player' }));
    await user.type(
      within(card).getByRole('searchbox', { name: 'Find a player by username' }),
      'lu',
    );
    const found = await within(card).findByRole('list', { name: 'Players found' });
    await user.click(within(found).getByRole('button', { name: 'Mute lucky_lou' }));
    expect(calls).toContainEqual({
      url: '/api/chat/mutes/lucky_lou',
      method: 'PUT',
      body: undefined,
    });
    expect(
      await within(found).findByRole('button', { name: 'Unmute lucky_lou' }),
    ).toBeInTheDocument();
    expect(within(card).getByText('Muted players · 2')).toBeInTheDocument();
  });

  it('turns table chat off', async () => {
    const calls = server();
    const { user } = renderApp('/profile', validSession());
    const toggle = await screen.findByRole('switch', { name: 'Show table chat' });
    expect(toggle).toBeChecked();
    await user.click(toggle);
    expect(calls).toContainEqual({
      url: '/api/users/me/table-chat',
      method: 'PUT',
      body: { showTableChat: false },
    });
    expect(await screen.findByRole('switch', { name: 'Show table chat' })).not.toBeChecked();
  });
});
