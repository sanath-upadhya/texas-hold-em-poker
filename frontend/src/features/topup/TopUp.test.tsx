import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeSocket } from '../../test/fakeSocket';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import { microLevel, pennyLane, seat, speeds, tableState } from '../../test/tableFixtures';
import { formatTimeLeft, formatWhen } from './format';

const low = { ...alice, chipBalance: 30 };

function topUpStatus(overrides: Record<string, unknown> = {}) {
  return {
    available: true,
    amount: 9_970,
    totalChips: 30,
    threshold: 1_000,
    topUpTo: 10_000,
    nextTopUpAt: null,
    ...overrides,
  };
}

describe('Chip top-up', () => {
  beforeEach(() => {
    localStorage.clear();
    FakeSocket.install();
  });

  it('offers free chips in the lobby when low, then shows when the next top-up is', async () => {
    let claimed = false;
    const fetch = mockFetch((url, init) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel()]);
      if (url === '/api/users/me/top-up' && init.method === 'POST') {
        claimed = true;
        return json(200, { ...alice, chipBalance: 10_000 });
      }
      if (url === '/api/users/me/top-up')
        return json(
          200,
          claimed
            ? topUpStatus({
                available: false,
                amount: 0,
                totalChips: 10_000,
                nextTopUpAt: new Date(Date.now() + 24 * 3600_000).toISOString(),
              })
            : topUpStatus(),
        );
      return json(200, claimed ? { ...alice, chipBalance: 10_000 } : low);
    });
    const { user } = renderApp('/lobby', validSession());

    const card = await screen.findByRole('region', { name: 'Free chips' });
    expect(card).toHaveTextContent('Get 9,970 free chips to bring you back up to 10,000');
    await user.click(within(card).getByRole('button', { name: 'Get 9,970 free chips' }));

    expect(await screen.findByText(/Next free top-up/)).toHaveTextContent(
      /Next free top-up tomorrow at .* \(in 24 h\)\./,
    );
    expect(screen.queryByRole('region', { name: 'Free chips' })).not.toBeInTheDocument();
    expect(screen.getByTitle('Chip balance')).toHaveTextContent('10,000');
    expect(
      fetch.mock.calls.some(([u, i]) => u === '/api/users/me/top-up' && i?.method === 'POST'),
    ).toBe(true);
  });

  it('tops up before Play when the balance is below the minimum buy-in', async () => {
    const calls: string[] = [];
    mockFetch((url, init) => {
      calls.push(`${init.method ?? 'GET'} ${url}`);
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel()]);
      if (url === '/api/users/me/top-up' && init.method === 'POST')
        return json(200, { ...alice, chipBalance: 10_000 });
      if (url === '/api/users/me/top-up') return json(200, topUpStatus());
      if (url.startsWith('/api/tables/levels/micro/play')) return json(200, { tableId: 7 });
      return json(200, low);
    });
    const { user, router } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('button', { name: 'Top up and play at blinds 1/2' }));

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/tables/7'));
    expect(calls.indexOf('POST /api/users/me/top-up')).toBeGreaterThanOrEqual(0);
    expect(calls.indexOf('POST /api/users/me/top-up')).toBeLessThan(
      calls.indexOf('POST /api/tables/levels/micro/play?speed=normal'),
    );
  });

  it('shows no top-up card with plenty of chips', async () => {
    mockFetch((url) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel()]);
      if (url === '/api/users/me/top-up')
        return json(200, topUpStatus({ available: false, amount: 0, totalChips: 50_000 }));
      return json(200, alice);
    });
    renderApp('/lobby', validSession());

    expect(await screen.findByRole('button', { name: 'Play at blinds 1/2' })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Free chips' })).not.toBeInTheDocument();
    expect(screen.queryByText(/Next free top-up/)).not.toBeInTheDocument();
  });

  describe('at the table, out of chips', () => {
    const busted = tableState({
      handNumber: 3,
      yourSeat: 2,
      seats: [
        seat(),
        seat({ seat: 2, playerId: 'alice-id', name: 'alice', avatar: 'FOX', stack: 0 }),
      ],
    });

    function server(balance: number, status: ReturnType<typeof topUpStatus>) {
      const calls: { url: string; method: string; body: unknown }[] = [];
      mockFetch((url, init) => {
        const method = init.method ?? 'GET';
        const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
        calls.push({ url, method, body });
        if (url === '/api/users/me') return json(200, { ...alice, chipBalance: balance });
        if (url === '/api/users/me/top-up' && method === 'POST')
          return json(200, { ...alice, chipBalance: 10_000 });
        if (url === '/api/users/me/top-up') return json(200, status);
        if (url === '/api/tables') return json(200, [pennyLane]);
        if (url === '/api/tables/socket-ticket')
          return json(201, { ticket: 't', expiresInSeconds: 30 });
        if (url === '/api/tables/1' && method === 'GET') return json(200, busted);
        return json(200, busted);
      });
      return calls;
    }

    it('tops up and buys back in at the same seat', async () => {
      const calls = server(0, topUpStatus({ amount: 10_000, totalChips: 0 }));
      const { user } = renderApp('/tables/1', validSession());

      const panel = await screen.findByRole('region', { name: 'Out of chips' });
      expect(panel).toHaveTextContent('Top up with 10,000 free chips');
      await user.click(within(panel).getByRole('button', { name: 'Top up & rebuy' }));

      await vi.waitFor(() =>
        expect(calls).toContainEqual({
          url: '/api/tables/1/seats',
          method: 'POST',
          body: { seat: 2, buyIn: 200 },
        }),
      );
      const order = calls.map((c) => `${c.method} ${c.url}`);
      expect(order.indexOf('POST /api/users/me/top-up')).toBeLessThan(
        order.indexOf('POST /api/tables/1/seats'),
      );
    });

    it('rebuys from the balance without a top-up when it covers the buy-in', async () => {
      const calls = server(150, topUpStatus({ available: false, amount: 0, totalChips: 150 }));
      const { user } = renderApp('/tables/1', validSession());

      const panel = await screen.findByRole('region', { name: 'Out of chips' });
      await vi.waitFor(() =>
        expect(within(panel).getByRole('button', { name: 'Rebuy' })).toBeEnabled(),
      );
      await user.click(within(panel).getByRole('button', { name: 'Rebuy' }));

      await vi.waitFor(() =>
        expect(calls).toContainEqual({
          url: '/api/tables/1/seats',
          method: 'POST',
          body: { seat: 2, buyIn: 150 },
        }),
      );
      expect(calls.some((c) => c.url === '/api/users/me/top-up' && c.method === 'POST')).toBe(
        false,
      );
    });

    it('says when the next top-up is while the cooldown runs', async () => {
      server(
        0,
        topUpStatus({
          available: false,
          amount: 0,
          totalChips: 0,
          nextTopUpAt: new Date(Date.now() + 90 * 60_000).toISOString(),
        }),
      );
      renderApp('/tables/1', validSession());

      const panel = await screen.findByRole('region', { name: 'Out of chips' });
      await vi.waitFor(() =>
        expect(panel).toHaveTextContent(/Next free top-up .* \(in 1 h 30 min\)/),
      );
      expect(within(panel).getByRole('button', { name: 'Rebuy' })).toBeDisabled();
    });
  });
});

describe('top-up times', () => {
  it('formats the time left', () => {
    expect(formatTimeLeft(24 * 3600_000)).toBe('24 h');
    expect(formatTimeLeft(90 * 60_000)).toBe('1 h 30 min');
    expect(formatTimeLeft(59 * 60_000 + 1)).toBe('1 h');
    expect(formatTimeLeft(10_000)).toBe('1 min');
  });

  it('says today or tomorrow', () => {
    const now = new Date(2026, 11, 4, 9, 0).getTime();
    expect(formatWhen(new Date(2026, 11, 4, 15, 40).toISOString(), now)).toBe('today at 3:40 PM');
    expect(formatWhen(new Date(2026, 11, 5, 9, 0).toISOString(), now)).toBe('tomorrow at 9:00 AM');
  });
});
