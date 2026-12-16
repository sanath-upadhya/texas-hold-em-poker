import { screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type {
  FoundPlayerResponse,
  FriendRequestResponse,
  FriendResponse,
  FriendsResponse,
} from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';

type Call = { url: string; method: string; body?: unknown };

const ago = (minutes: number) => new Date(Date.now() - minutes * 60_000).toISOString();
const friend = (username: string, avatar: FriendResponse['avatar'] = 'FOX'): FriendResponse => ({
  username,
  avatar,
  since: '2026-11-20T10:00:00Z',
  online: false,
  lastSeenAt: null,
  activity: null,
});
const request = (id: number, username: string, minutes = 5): FriendRequestResponse => ({
  id,
  username,
  avatar: 'HEART',
  sentAt: ago(minutes),
});

/** The server's friends for alice, changing as she accepts, declines, cancels and removes. */
function server(
  start: Partial<FriendsResponse> = {},
  found: FoundPlayerResponse[] = [],
  me = { ...alice },
) {
  const calls: Call[] = [];
  const state: FriendsResponse = { pollSeconds: 30, friends: [], received: [], sent: [], ...start };
  mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
    calls.push({ url, method, body });
    if (url === '/api/friends') return json(200, state);
    if (url.startsWith('/api/friends/search?q=')) {
      const q = decodeURIComponent(url.split('q=')[1]).toLowerCase();
      return json(
        200,
        found.filter((p) => p.username.startsWith(q)),
      );
    }
    if (url === '/api/friends/requests' && method === 'POST') {
      state.sent = [request(90, body.username, 0), ...state.sent];
      return json(200, state);
    }
    const accept = /^\/api\/friends\/requests\/(\d+)\/accept$/.exec(url);
    if (accept) {
      const r = state.received.find((x) => x.id === Number(accept[1]))!;
      state.received = state.received.filter((x) => x !== r);
      state.friends = [...state.friends, friend(r.username, r.avatar)];
      return json(200, state);
    }
    const decline = /^\/api\/friends\/requests\/(\d+)\/decline$/.exec(url);
    if (decline) {
      state.received = state.received.filter((x) => x.id !== Number(decline[1]));
      return new Response(null, { status: 204 });
    }
    const cancel = /^\/api\/friends\/requests\/(\d+)$/.exec(url);
    if (cancel && method === 'DELETE') {
      state.sent = state.sent.filter((x) => x.id !== Number(cancel[1]));
      return new Response(null, { status: 204 });
    }
    const remove = /^\/api\/friends\/([^/]+)$/.exec(url);
    if (remove && method === 'DELETE') {
      state.friends = state.friends.filter((f) => f.username !== remove[1]);
      return new Response(null, { status: 204 });
    }
    if (url === '/api/private-tables/invitations')
      return json(200, { pollSeconds: 30, invites: [] });
    if (url === '/api/users/me/appear-offline' && method === 'PUT') {
      me.appearOffline = body.appearOffline;
      return json(200, me);
    }
    if (url === '/api/users/me') return json(200, me);
    return json(200, []);
  });
  return calls;
}

describe('Friends', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('lists friends, requests for you and requests you sent on the profile', async () => {
    server({
      friends: [friend('marco', 'DIAMOND')],
      received: [request(1, 'priya_k')],
      sent: [request(2, 'jules', 120)],
    });
    renderApp('/profile', validSession());

    const section = await screen.findByRole('region', { name: /Friends/ });
    expect(
      await within(section).findByRole('listitem', { name: 'Friend request from priya_k' }),
    ).toHaveTextContent('Wants to be friends · 5 min ago');
    expect(within(section).getByRole('list', { name: 'Your friends' })).toHaveTextContent('marco');
    expect(within(section).getByRole('list', { name: 'Requests you sent' })).toHaveTextContent(
      'Waiting · 2 h ago',
    );
    expect(
      screen.getByRole('link', { name: 'Your profile, 1 friend request' }),
    ).toBeInTheDocument();
  });

  it('accepts and declines requests', async () => {
    const calls = server({ received: [request(1, 'priya_k'), request(3, 'dealer_dan')] });
    const { user } = renderApp('/profile', validSession());

    const priya = await screen.findByRole('listitem', { name: 'Friend request from priya_k' });
    await user.click(within(priya).getByRole('button', { name: 'Accept' }));
    expect(await screen.findByRole('list', { name: 'Your friends' })).toHaveTextContent('priya_k');

    const dan = screen.getByRole('listitem', { name: 'Friend request from dealer_dan' });
    await user.click(within(dan).getByRole('button', { name: 'Decline' }));
    await waitFor(() =>
      expect(
        screen.queryByRole('listitem', { name: /Friend request from/ }),
      ).not.toBeInTheDocument(),
    );
    expect(calls).toContainEqual({ url: '/api/friends/requests/3/decline', method: 'POST' });
    expect(screen.getByRole('link', { name: 'Your profile' })).toBeInTheDocument();
  });

  it('asks before removing a friend', async () => {
    const calls = server({ friends: [friend('lucky_lena'), friend('marco')] });
    const { user } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('button', { name: 'Remove lucky_lena' }));
    expect(screen.getByText(/from your friends\? They won't be told\./)).toBeInTheDocument();
    const list = screen.getByRole('list', { name: 'Your friends' });
    await user.click(within(list).getByRole('button', { name: 'Cancel' }));
    expect(calls.some((c) => c.method === 'DELETE')).toBe(false);

    await user.click(screen.getByRole('button', { name: 'Remove lucky_lena' }));
    await user.click(within(list).getByRole('button', { name: 'Remove' }));
    await waitFor(() =>
      expect(screen.getByRole('list', { name: 'Your friends' })).not.toHaveTextContent(
        'lucky_lena',
      ),
    );
    expect(calls).toContainEqual({ url: '/api/friends/lucky_lena', method: 'DELETE' });
  });

  it('finds players and sends a request, and cancels it', async () => {
    const calls = server({}, [
      { username: 'mar_k', avatar: 'BEAR', relation: 'NONE' },
      { username: 'marco', avatar: 'DIAMOND', relation: 'FRIEND' },
      { username: 'marty22', avatar: 'FROG', relation: 'REQUEST_SENT' },
    ]);
    const { user } = renderApp('/profile', validSession());

    expect(await screen.findByText(/No friends yet/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add friend' }));
    await user.type(screen.getByLabelText('Find a player by username'), 'mar');

    const found = await screen.findByRole('list', { name: 'Players found' });
    expect(within(found).getByText('Friends')).toBeInTheDocument();
    expect(within(found).getByText('Request sent')).toBeInTheDocument();
    await user.click(within(found).getByRole('button', { name: 'Send friend request to mar_k' }));
    expect(calls).toContainEqual({
      url: '/api/friends/requests',
      method: 'POST',
      body: { username: 'mar_k' },
    });

    const sent = await screen.findByRole('list', { name: 'Requests you sent' });
    await user.click(within(sent).getByRole('button', { name: 'Cancel request to mar_k' }));
    await waitFor(() =>
      expect(screen.queryByRole('list', { name: 'Requests you sent' })).not.toBeInTheDocument(),
    );
  });

  it('shows a notice in the lobby that opens the profile', async () => {
    server({ received: [request(1, 'priya_k'), request(3, 'dealer_dan')] });
    const { user, router } = renderApp('/lobby', validSession());

    const notice = await screen.findByRole('link', {
      name: /priya_k and 1 other want to be your friend/,
    });
    await user.click(notice);
    await waitFor(() => expect(router.state.location.pathname).toBe('/profile'));
    expect(router.state.location.hash).toBe('#friends');
  });

  it('shows no notice or dot without requests', async () => {
    server();
    renderApp('/lobby', validSession());

    expect(await screen.findByRole('link', { name: 'Your profile' })).toBeInTheDocument();
    expect(screen.queryByText(/want(s)? to be your friend/)).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: /Friends online/ })).not.toBeInTheDocument();
  });

  describe('online status', () => {
    const presenceFriends = (): FriendResponse[] => [
      { ...friend('marco', 'DIAMOND'), lastSeenAt: ago(180) },
      { ...friend('aiko', 'CAT'), lastSeenAt: ago(60 * 24 * 6) },
      { ...friend('lena.v', 'OWL'), online: true, lastSeenAt: ago(1) },
      { ...friend('newbie', 'FROG') },
      {
        ...friend('priya_k', 'HEART'),
        online: true,
        lastSeenAt: ago(0),
        activity: { kind: 'PUBLIC', placeId: 12, placeName: 'Main Street 1' },
      },
      {
        ...friend('tomasz', 'BEAR'),
        online: true,
        lastSeenAt: ago(0),
        activity: { kind: 'PRIVATE', placeId: null, placeName: null },
      },
      {
        ...friend('kofi', 'FOX'),
        online: true,
        lastSeenAt: ago(0),
        activity: { kind: 'PRACTICE', placeId: null, placeName: null },
      },
    ];

    it('lists friends on the profile online first, with where they play or when last seen', async () => {
      server({ friends: presenceFriends() });
      renderApp('/profile', validSession());

      const list = await screen.findByRole('list', { name: 'Your friends' });
      const rows = within(list)
        .getAllByRole('listitem')
        .map((li) => li.textContent);
      expect(rows).toEqual([
        expect.stringContaining('kofiPracticing'),
        expect.stringContaining('priya_kPlaying at Main Street 1'),
        expect.stringContaining('tomaszAt a private table'),
        expect.stringContaining('lena.vOnline'),
        expect.stringContaining('marcoLast seen 3 h ago'),
        expect.stringContaining('aikoLast seen 6 days ago'),
        expect.stringContaining('newbieOffline'),
      ]);
      expect(screen.getByRole('heading', { name: /Your friends/, level: 3 })).toHaveTextContent(
        'Your friends · 4 online',
      );
      // Join is in the lobby, not on the profile.
      expect(within(list).queryByRole('link', { name: /Join/ })).not.toBeInTheDocument();
    });

    it('shows friends online in the lobby, with Join for a public table', async () => {
      server({ friends: presenceFriends() });
      const { user, router } = renderApp('/lobby', validSession());

      const card = await screen.findByRole('region', { name: 'Friends online · 4' });
      const online = within(card).getByRole('list', { name: 'Friends online' });
      expect(within(online).getAllByRole('listitem')).toHaveLength(4);
      expect(online).not.toHaveTextContent('marco');
      expect(online).toHaveTextContent('tomaszAt a private table');
      // Only a public table can be joined.
      expect(within(card).getAllByRole('link', { name: /^Join/ })).toHaveLength(1);

      await user.click(within(card).getByRole('link', { name: 'Join priya_k at Main Street 1' }));
      await waitFor(() => expect(router.state.location.pathname).toBe('/tables/12'));
    });

    it('lists only the first four online friends in the lobby', async () => {
      const many = ['a1', 'a2', 'a3', 'a4', 'a5', 'a6'].map((name) => ({
        ...friend(name),
        online: true,
        lastSeenAt: ago(0),
      }));
      server({ friends: many });
      renderApp('/lobby', validSession());

      const card = await screen.findByRole('region', { name: 'Friends online · 6' });
      expect(within(card).getAllByRole('listitem')).toHaveLength(4);
      expect(within(card).getByRole('link', { name: 'and 2 more online' })).toHaveAttribute(
        'href',
        '/profile#friends',
      );
    });
  });

  describe('appear offline', () => {
    it('turns on from the profile and back off', async () => {
      const calls = server({ friends: [friend('marco')] });
      const { user } = renderApp('/profile', validSession());

      const section = await screen.findByRole('region', { name: /Friends/ });
      const toggle = await within(section).findByRole('switch', { name: 'Appear offline' });
      expect(toggle).not.toBeChecked();
      expect(section).toHaveTextContent('Friends see when you are online and where you play.');

      await user.click(toggle);
      await waitFor(() => expect(toggle).toBeChecked());
      expect(section).toHaveTextContent('Appearing offline');
      expect(section).toHaveTextContent('Friends see you as offline. You still see them.');
      expect(calls).toContainEqual({
        url: '/api/users/me/appear-offline',
        method: 'PUT',
        body: { appearOffline: true },
      });

      await user.click(toggle);
      await waitFor(() => expect(toggle).not.toBeChecked());
      expect(section).toHaveTextContent('Online');
    });

    it('reminds you in the lobby while you appear offline', async () => {
      server({ friends: [{ ...friend('lena.v'), online: true, lastSeenAt: ago(0) }] }, [], {
        ...alice,
        appearOffline: true,
      });
      const { user, router } = renderApp('/lobby', validSession());

      const card = await screen.findByRole('region', { name: 'Friends online · 1' });
      await waitFor(() => expect(card).toHaveTextContent('You appear offline to friends.'));
      await user.click(within(card).getByRole('link', { name: 'Change' }));
      await waitFor(() => expect(router.state.location.pathname).toBe('/profile'));
      expect(router.state.location.hash).toBe('#friends');
    });

    it('shows no reminder when you appear online', async () => {
      server({ friends: [{ ...friend('lena.v'), online: true, lastSeenAt: ago(0) }] });
      renderApp('/lobby', validSession());

      const card = await screen.findByRole('region', { name: 'Friends online · 1' });
      expect(card).not.toHaveTextContent('You appear offline');
    });
  });
});
