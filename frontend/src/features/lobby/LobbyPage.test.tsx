import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';
import { microLevel, pennyLane, speeds } from '../../test/tableFixtures';

describe('LobbyPage', () => {
  beforeEach(() => localStorage.clear());

  it('shows the user and their current balance from /api/users/me', async () => {
    const fetch = mockFetch(withLobby(() => json(200, { ...alice, chipBalance: 48_200 })));
    renderApp('/lobby', validSession());

    expect(await screen.findByTitle('Chip balance')).toHaveTextContent('48,200');
    expect(screen.getByText('alice')).toBeInTheDocument();
    expect(new Headers(fetch.mock.calls[0][1]?.headers).get('Authorization')).toBe(
      'Bearer saved-token',
    );
  });

  it('logs out back to the sign-in page', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { user, router, services } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('button', { name: 'Log out' }));

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(services.auth.getState().token).toBeNull();
  });

  it('signs out when the server rejects the token', async () => {
    mockFetch(() => json(401, { status: 401 }));
    const { router } = renderApp('/lobby', validSession());

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
  });

  it('lists the stake levels with their tables and opens one', async () => {
    const full = { ...pennyLane, id: 2, name: 'Penny Lane 2', players: 6 };
    mockFetch((url) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel([pennyLane, full])]);
      return json(200, alice);
    });
    const { user, router } = renderApp('/lobby', validSession());

    expect(await screen.findByRole('heading', { name: 'Blinds 1/2' })).toBeInTheDocument();
    expect(screen.getByText('Buy-in 40–200 · 7/12 seated at 2 tables')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Penny Lane' })).toBeInTheDocument();
    expect(screen.getByText('1/6 seated')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Watch Penny Lane 2' })).toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: 'Join Penny Lane' }));
    expect(router.state.location.pathname).toBe('/tables/1');
  });

  it('plays: the server picks a table at those stakes', async () => {
    const fetch = mockFetch((url) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel()]);
      if (url === '/api/tables/levels/micro/play?speed=normal') return json(200, { tableId: 7 });
      return json(200, alice);
    });
    const { user, router } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('button', { name: 'Play at blinds 1/2' }));

    expect(router.state.location.pathname).toBe('/tables/7');
    const call = fetch.mock.calls.find(
      ([url]) => url === '/api/tables/levels/micro/play?speed=normal',
    );
    expect(call?.[1]?.method).toBe('POST');
  });

  it('says when every table at those stakes is full', async () => {
    mockFetch((url) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel()]);
      if (url.startsWith('/api/tables/levels/micro/play'))
        return json(409, {
          status: 409,
          detail: 'Every table at these stakes is full. Try again soon.',
        });
      return json(200, alice);
    });
    const { user, router } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('button', { name: 'Play at blinds 1/2' }));

    expect(
      await screen.findByText('Every table at these stakes is full. Try again soon.'),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
  });

  it('says when no tables are open', async () => {
    mockFetch((url) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel([])]);
      return json(200, alice);
    });
    renderApp('/lobby', validSession());
    expect(await screen.findByText('No tables are open')).toBeInTheDocument();
  });

  it('switches to Turbo tables, plays at Turbo, and remembers the choice', async () => {
    const turbo = {
      ...pennyLane,
      id: 3,
      name: 'Penny Lane Turbo',
      speed: 'turbo',
      actionSeconds: 15,
    };
    const fetch = mockFetch((url) => {
      if (url === '/api/tables/speeds') return json(200, speeds);
      if (url === '/api/private-tables') return json(200, []);
      if (url === '/api/tables/levels') return json(200, [microLevel([pennyLane, turbo])]);
      if (url === '/api/tables/levels/micro/play?speed=turbo') return json(200, { tableId: 3 });
      return json(200, alice);
    });
    const { user, router, unmount } = renderApp('/lobby', validSession());

    expect(await screen.findByRole('button', { name: 'Normal' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(await screen.findByRole('heading', { name: 'Penny Lane' })).toBeInTheDocument();
    expect(screen.getByText('30 s per move · 45 s time bank')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Turbo' }));
    expect(screen.getByRole('button', { name: 'Turbo' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByText('15 s per move · 20 s time bank')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Penny Lane Turbo' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Penny Lane' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Play at blinds 1/2' }));
    expect(router.state.location.pathname).toBe('/tables/3');
    expect(
      fetch.mock.calls.some(([url]) => url === '/api/tables/levels/micro/play?speed=turbo'),
    ).toBe(true);

    unmount();
    renderApp('/lobby', validSession());
    expect(await screen.findByRole('button', { name: 'Turbo' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
  });
});
