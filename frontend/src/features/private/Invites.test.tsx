import { screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type {
  InvitablePlayerResponse,
  ReceivedInviteResponse,
  SentInviteResponse,
} from '../../core/api/types';
import { FakeSocket } from '../../test/fakeSocket';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import { privateTable, receivedInvite, sentInvite } from '../../test/privateTableFixtures';
import { tableState } from '../../test/tableFixtures';
import { sentAgo } from './format';

type Call = { url: string; method: string; body?: unknown };

/** The lobby, with `invites` waiting for alice. */
function lobby(invites: ReceivedInviteResponse[]) {
  const calls: Call[] = [];
  let waiting = [...invites];
  mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    calls.push({ url, method });
    if (url === '/api/private-tables/invitations')
      return json(200, { pollSeconds: 30, invites: waiting });
    const decline = /^\/api\/private-tables\/invitations\/(\d+)\/decline$/.exec(url);
    if (decline) {
      waiting = waiting.filter((i) => i.id !== Number(decline[1]));
      return new Response(null, { status: 204 });
    }
    if (url === '/api/private-tables/invitations/31/accept')
      return json(200, privateTable({ id: 9, host: false, hostName: 'priya' }));
    if (url === '/api/private-tables/invitations/32/accept')
      return json(404, { status: 404, detail: "This invite doesn't work anymore" });
    if (url === '/api/tables/levels' || url === '/api/tables/speeds') return json(200, []);
    if (url === '/api/private-tables') return json(200, []);
    if (url === '/api/tables/9') return json(200, tableState({ tableId: 9, privateTable: true }));
    if (url === '/api/tables/socket-ticket')
      return json(201, { ticket: 't', expiresInSeconds: 30 });
    if (url.startsWith('/api/private-tables/9')) return json(200, privateTable({ id: 9 }));
    return json(200, alice);
  });
  return calls;
}

/** Alice's private table 7, with her search results and sent invites. */
function hostTable({
  host = true,
  sent = [] as SentInviteResponse[],
  friends = [] as InvitablePlayerResponse[],
}: { host?: boolean; sent?: SentInviteResponse[]; friends?: InvitablePlayerResponse[] } = {}) {
  const calls: Call[] = [];
  let list = [...sent];
  mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
    calls.push({ url, method, body });
    if (url === '/api/users/me') return json(200, alice);
    if (url === '/api/tables/7')
      return json(200, tableState({ tableId: 7, name: 'Friday night', privateTable: true }));
    if (url === '/api/tables/socket-ticket')
      return json(201, { ticket: 't', expiresInSeconds: 30 });
    if (url === '/api/private-tables/7') return json(200, privateTable({ host }));
    if (url.startsWith('/api/private-tables/7/players?q=')) {
      const q = decodeURIComponent(url.split('q=')[1]).toLowerCase();
      return json(
        200,
        [
          { username: 'priya', avatar: 'HEART', member: true, invited: false, online: false },
          { username: 'prakash', avatar: 'CLUB', member: false, invited: false, online: false },
          { username: 'pranav', avatar: null, member: false, invited: true, online: false },
        ].filter((p) => p.username.startsWith(q)),
      );
    }
    if (url === '/api/private-tables/7/friends') return json(200, friends);
    if (url === '/api/private-tables/7/invites' && method === 'GET') return json(200, list);
    if (url === '/api/private-tables/7/invites' && method === 'POST') {
      const made = sentInvite({ id: 50, username: body.username, avatar: 'CLUB' });
      list = [made, ...list.filter((s) => s.username !== body.username)];
      return json(201, made);
    }
    const cancel = /^\/api\/private-tables\/7\/invites\/(\d+)$/.exec(url);
    if (cancel && method === 'DELETE') {
      list = list.filter((s) => s.id !== Number(cancel[1]));
      return new Response(null, { status: 204 });
    }
    if (url === '/api/private-tables/invitations')
      return json(200, { pollSeconds: 30, invites: [] });
    return json(200, []);
  });
  return calls;
}

describe('Invites by username', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    FakeSocket.install();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('shows invites at the top of the lobby with a badge on the Lobby tab, and joins', async () => {
    const calls = lobby([receivedInvite()]);
    const { user, router } = renderApp('/lobby', validSession());

    const card = await screen.findByRole('article', {
      name: "priya invited you to Priya's kitchen table",
    });
    expect(card).toHaveTextContent('priya invited you · 2 min ago');
    expect(card).toHaveTextContent('Blinds 5/10 · Turbo 15 s');
    expect(card).toHaveTextContent('2/6 seated');
    expect(screen.getAllByRole('link', { name: 'Lobby, 1 invite' }).length).toBeGreaterThan(0);

    await user.click(within(card).getByRole('button', { name: 'Join table' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/tables/9'));
    expect(calls).toContainEqual({
      url: '/api/private-tables/invitations/31/accept',
      method: 'POST',
    });
  });

  it('declines an invite, and says when one no longer works', async () => {
    const calls = lobby([
      receivedInvite(),
      receivedInvite({ id: 32, invitedBy: 'marco', name: 'Sunday grind' }),
    ]);
    const { user } = renderApp('/lobby', validSession());

    const priya = await screen.findByRole('article', { name: /^priya invited you/ });
    expect(screen.getAllByRole('link', { name: 'Lobby, 2 invites' }).length).toBeGreaterThan(0);
    await user.click(within(priya).getByRole('button', { name: 'Decline' }));
    await waitFor(() =>
      expect(screen.queryByRole('article', { name: /^priya invited you/ })).not.toBeInTheDocument(),
    );
    expect(calls).toContainEqual({
      url: '/api/private-tables/invitations/31/decline',
      method: 'POST',
    });

    const marco = screen.getByRole('article', { name: /^marco invited you/ });
    await user.click(within(marco).getByRole('button', { name: 'Join table' }));
    expect(await within(marco).findByText("This invite doesn't work anymore")).toBeInTheDocument();
  });

  it('shows no invites section or badge when there are none', async () => {
    lobby([]);
    renderApp('/lobby', validSession());

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getAllByRole('link', { name: 'Lobby' }).length).toBeGreaterThan(0),
    );
    expect(screen.queryByRole('heading', { name: 'Invites for you' })).not.toBeInTheDocument();
  });

  it('lets the host find a player and invite them', async () => {
    const calls = hostTable({
      sent: [sentInvite(), sentInvite({ id: 42, username: 'lena', status: 'DECLINED' })],
    });
    const { user } = renderApp('/tables/7', validSession());
    await user.click(await screen.findByRole('button', { name: 'Invite friends' }));
    const dialog = screen.getByRole('dialog', { name: 'Invite friends' });

    const invited = await within(dialog).findByRole('list', { name: 'Invited' });
    expect(invited).toHaveTextContent('marcoWaiting');
    expect(invited).toHaveTextContent('lenaDeclined');

    await user.type(
      within(dialog).getByRole('searchbox', { name: 'Invite friends or players' }),
      'pr',
    );
    const found = await within(dialog).findByRole('list', { name: 'Players found' });
    expect(found).toHaveTextContent('priyaAt this table');
    expect(found).toHaveTextContent('pranavInvited');

    await user.click(within(found).getByRole('button', { name: 'Invite prakash' }));
    expect(calls).toContainEqual({
      url: '/api/private-tables/7/invites',
      method: 'POST',
      body: { username: 'prakash' },
    });
    expect(await within(invited).findByText('prakash')).toBeInTheDocument();

    await user.click(within(invited).getByRole('button', { name: 'Cancel invite to marco' }));
    await waitFor(() => expect(within(invited).queryByText('marco')).not.toBeInTheDocument());
    expect(calls).toContainEqual({ url: '/api/private-tables/7/invites/41', method: 'DELETE' });

    await user.click(within(invited).getByRole('button', { name: 'Invite again lena' }));
    expect(calls).toContainEqual({
      url: '/api/private-tables/7/invites',
      method: 'POST',
      body: { username: 'lena' },
    });
  });

  it('says when no name matches, and only searches from two letters', async () => {
    const calls = hostTable();
    const { user } = renderApp('/tables/7', validSession());
    await user.click(await screen.findByRole('button', { name: 'Invite friends' }));
    const dialog = screen.getByRole('dialog', { name: 'Invite friends' });
    const box = within(dialog).getByRole('searchbox', { name: 'Invite friends or players' });

    await user.type(box, 'z');
    await new Promise((r) => setTimeout(r, 400));
    expect(calls.some((c) => c.url.includes('/players?'))).toBe(false);

    await user.type(box, 'q');
    expect(
      await within(dialog).findByText('No player’s name starts with “zq”.'),
    ).toBeInTheDocument();
  });

  it('lists your friends to invite, and searches them and other players in one box', async () => {
    const calls = hostTable({
      friends: [
        { username: 'ace_ricardo', avatar: 'ACE', member: false, invited: false, online: false },
        { username: 'lucky_lena', avatar: 'FOX', member: false, invited: true, online: false },
        { username: 'marco', avatar: 'DIAMOND', member: true, invited: false, online: false },
        { username: 'river_rat', avatar: 'SHARK', member: false, invited: false, online: true },
      ],
    });
    const { user } = renderApp('/tables/7', validSession());
    await user.click(await screen.findByRole('button', { name: 'Invite friends' }));
    const dialog = screen.getByRole('dialog', { name: 'Invite friends' });

    const friends = await within(dialog).findByRole('list', { name: 'Friends' });
    expect(within(dialog).getByText('Your friends · 4')).toBeInTheDocument();
    // Online friends come first and say so.
    const rows = within(friends).getAllByRole('listitem');
    expect(rows[0]).toHaveTextContent('river_ratOnline');
    expect(rows[1]).toHaveTextContent('ace_ricardo');
    expect(rows[1]).not.toHaveTextContent('Online');
    expect(friends).toHaveTextContent('marcoAt this table');
    expect(friends).toHaveTextContent('lucky_lenaInvited');
    await user.click(within(friends).getByRole('button', { name: 'Invite river_rat' }));
    expect(calls).toContainEqual({
      url: '/api/private-tables/7/invites',
      method: 'POST',
      body: { username: 'river_rat' },
    });

    // Friends match anywhere in the name at once; other players by prefix from two letters.
    const box = within(dialog).getByRole('searchbox', { name: 'Invite friends or players' });
    await user.type(box, 'r');
    expect(friends).not.toHaveTextContent('lucky_lena');
    expect(friends).toHaveTextContent('ace_ricardo');
    expect(
      within(dialog).getByText('Type at least 2 letters to search all players.'),
    ).toBeInTheDocument();

    await user.clear(box);
    await user.type(box, 'pr');
    expect(await within(dialog).findByText('None of your friends match “pr”.')).toBeInTheDocument();
    const found = await within(dialog).findByRole('list', { name: 'Players found' });
    expect(found).toHaveTextContent('prakash');
  });

  it('shows the search only to the host', async () => {
    hostTable({ host: false });
    const { user } = renderApp('/tables/7', validSession());
    await user.click(await screen.findByRole('button', { name: 'Invite friends' }));
    const dialog = screen.getByRole('dialog', { name: 'Invite friends' });

    expect(within(dialog).queryByRole('searchbox')).not.toBeInTheDocument();
  });
});

describe('sentAgo', () => {
  const now = Date.parse('2026-12-05T12:00:00Z');
  it.each([
    ['2026-12-05T11:59:40Z', 'just now'],
    ['2026-12-05T11:55:00Z', '5 min ago'],
    ['2026-12-05T09:00:00Z', '3 h ago'],
    ['2026-12-04T11:00:00Z', '1 day ago'],
    ['2026-12-02T12:00:00Z', '3 days ago'],
  ])('%s is %s', (sentAt, text) => {
    expect(sentAgo(sentAt, now)).toBe(text);
  });
});
