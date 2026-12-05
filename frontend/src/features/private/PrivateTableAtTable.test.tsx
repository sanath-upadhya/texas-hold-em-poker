import { screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeSocket } from '../../test/fakeSocket';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import { privateTable } from '../../test/privateTableFixtures';
import { tableState } from '../../test/tableFixtures';
import { summary } from '../../test/historyFixtures';

const friday = tableState({ tableId: 7, name: 'Friday night', privateTable: true });

/** A private table page (id 7); `info` answers GET /api/private-tables/7. */
function server(info: () => Response = () => json(200, privateTable())) {
  const calls: { url: string; method: string }[] = [];
  mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    calls.push({ url, method });
    if (url === '/api/users/me') return json(200, alice);
    if (url === '/api/tables') return json(200, []);
    if (url === '/api/tables/socket-ticket')
      return json(201, { ticket: 't', expiresInSeconds: 30 });
    if (url === '/api/tables/7') return json(200, friday);
    if (url === '/api/private-tables/7' && method === 'GET') return info();
    if (url === '/api/private-tables/7/invite-code')
      return json(200, privateTable({ inviteCode: 'NEW234' }));
    if (url === '/api/private-tables/7/close') return new Response(null, { status: 204 });
    return json(200, []);
  });
  return calls;
}

describe('A private table', () => {
  beforeEach(() => FakeSocket.install());
  afterEach(() => vi.unstubAllGlobals());

  it('shows a lock and lets members copy the invite', async () => {
    server(() => json(200, privateTable({ host: false })));
    const { user } = renderApp('/tables/7', validSession());

    expect(await screen.findByRole('heading', { name: 'Friday night' })).toBeInTheDocument();
    expect(screen.getByTitle('Private table')).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: 'Invite friends' }));

    const dialog = screen.getByRole('dialog', { name: 'Invite friends' });
    expect(within(dialog).getByRole('textbox', { name: 'Invite link' })).toHaveValue(
      `${window.location.origin}/join/K7QM42`,
    );
    expect(within(dialog).getByText('K7QM42')).toBeInTheDocument();
    // Not the host: no host controls.
    expect(within(dialog).queryByRole('button', { name: 'New link' })).not.toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Copy invite' }));
    expect(await navigator.clipboard.readText()).toBe(
      `Join my poker table "Friday night" on Hold'em: ${window.location.origin}/join/K7QM42 (code K7QM42)`,
    );
    expect(within(dialog).getByRole('button', { name: 'Copied' })).toBeInTheDocument();
  });

  it('opens the invite on arrival from Create, and offers the share sheet where there is one', async () => {
    server();
    const share = vi.fn(() => Promise.resolve());
    Object.defineProperty(navigator, 'share', { value: share, configurable: true });
    const { user, router } = renderApp('/lobby', validSession());
    await router.navigate('/tables/7', { state: { invite: true } });

    const dialog = await screen.findByRole('dialog', { name: 'Invite friends' });
    await user.click(within(dialog).getByRole('button', { name: 'Share…' }));
    expect(share).toHaveBeenCalledWith({
      title: 'Friday night',
      text: `Join my poker table "Friday night" on Hold'em: ${window.location.origin}/join/K7QM42 (code K7QM42)`,
    });
    Reflect.deleteProperty(navigator, 'share');
  });

  it('lets the host make a new link and close the table', async () => {
    const calls = server();
    const { user } = renderApp('/tables/7', validSession());
    await user.click(await screen.findByRole('button', { name: 'Invite friends' }));
    const dialog = screen.getByRole('dialog', { name: 'Invite friends' });

    await user.click(within(dialog).getByRole('button', { name: 'New link' }));
    expect(await within(dialog).findByText('NEW234')).toBeInTheDocument();
    expect(
      within(dialog).getByText('New link ready. The old one no longer works.'),
    ).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Close table' }));
    expect(
      within(dialog).getByText(
        "Close Friday night? Any hand in progress plays out, then everyone's chips go back to their balance.",
      ),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Keep it open' }));
    await user.click(within(dialog).getByRole('button', { name: 'Close table' }));
    await user.click(within(dialog).getByRole('button', { name: 'Close table' }));

    expect(calls).toContainEqual({ url: '/api/private-tables/7/close', method: 'POST' });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('says when the host is closing it, and when it has closed', async () => {
    server(() => json(200, privateTable({ closing: true })));
    const first = renderApp('/tables/7', validSession());

    expect(
      await screen.findByText(
        "The host is closing this table. It ends after this hand, and everyone's chips go back to their balance.",
      ),
    ).toBeInTheDocument();

    first.unmount();
    server(() => json(404, { status: 404, detail: 'No private table 7' }));
    renderApp('/tables/7', validSession());
    expect(await screen.findByText(/This private table has closed/)).toBeInTheDocument();
    expect(screen.getByText('Back to the lobby')).toHaveAttribute('href', '/lobby');
  });

  it('marks private-table hands in the history', async () => {
    mockFetch((url) => {
      if (url.startsWith('/api/hands?'))
        return json(200, {
          hands: [summary({ privateTable: true, tableName: 'Friday night' })],
          hasMore: false,
        });
      if (url === '/api/hands/stats')
        return json(200, { handsPlayed: 1, handsWon: 1, netResult: 675 });
      return json(200, alice);
    });
    renderApp('/history', validSession());

    expect(await screen.findByText(/Friday night \(private\)/)).toBeInTheDocument();
  });
});
