import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { alice, authResponse, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import { invite, privateOptions, privateTable } from '../../test/privateTableFixtures';

/** Answers the lobby's lists (no public tables) and `/api/users/me`; the rest goes to `handler`. */
function lobbyWith(handler: (url: string, init: RequestInit) => Response | undefined) {
  return mockFetch((url, init) => {
    const answer = handler(url, init);
    if (answer) return answer;
    if (url === '/api/tables/levels' || url === '/api/tables/speeds') return json(200, []);
    if (url === '/api/private-tables') return json(200, []);
    return json(200, alice);
  });
}

describe('Private tables', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  it('lists your private tables in the lobby and offers Create a table', async () => {
    lobbyWith((url) =>
      url === '/api/private-tables'
        ? json(200, [privateTable({ host: false, hostName: 'priya', name: 'Kitchen table' })])
        : undefined,
    );
    const { user, router } = renderApp('/lobby', validSession());

    const list = await screen.findByRole('list', { name: 'Your private tables' });
    expect(within(list).getByRole('heading', { name: 'Kitchen table' })).toBeInTheDocument();
    expect(list).toHaveTextContent('Host priya · Blinds 5/10 · Normal 30 s');
    expect(list).toHaveTextContent('3/6 seated');

    await user.click(screen.getByRole('link', { name: 'Create a table' }));
    expect(router.state.location.pathname).toBe('/private/new');
  });

  it("hides Create a table while you host one, and shows when it's closing", async () => {
    lobbyWith((url) =>
      url === '/api/private-tables' ? json(200, [privateTable({ closing: true })]) : undefined,
    );
    const { user, router } = renderApp('/lobby', validSession());

    const list = await screen.findByRole('list', { name: 'Your private tables' });
    expect(list).toHaveTextContent("You're the host");
    expect(list).toHaveTextContent('Closing after this hand');
    expect(screen.queryByRole('link', { name: 'Create a table' })).not.toBeInTheDocument();

    await user.click(within(list).getByRole('link', { name: 'Open Friday night' }));
    expect(router.state.location.pathname).toBe('/tables/7');
  });

  it('takes a typed or pasted invite code to the invite', async () => {
    lobbyWith((url) =>
      url === '/api/private-tables/invites/K7QM42' ? json(200, invite()) : undefined,
    );
    const { user, router } = renderApp('/lobby', validSession());

    const box = await screen.findByLabelText('Got an invite code?');
    await user.type(box, 'k7q');
    await user.click(screen.getByRole('button', { name: 'Join' }));
    expect(screen.getByText('An invite code has 6 letters and numbers.')).toBeInTheDocument();

    await user.type(box, '-m42');
    await user.click(screen.getByRole('button', { name: 'Join' }));
    expect(router.state.location.pathname).toBe('/join/K7QM42');
    expect(
      await screen.findByRole('heading', { name: "Priya's kitchen table" }),
    ).toBeInTheDocument();
  });

  it('creates a table with the chosen settings and goes to it', async () => {
    const fetch = lobbyWith((url, init) => {
      if (url === '/api/private-tables/options') return json(200, privateOptions);
      if (url === '/api/private-tables' && init.method === 'POST')
        return json(201, privateTable({ name: 'Poker night', players: 0 }));
      return undefined;
    });
    const { user, router } = renderApp('/private/new', validSession());

    const name = await screen.findByLabelText('Table name');
    expect(name).toHaveValue("alice's table");
    expect(screen.getByRole('button', { name: '5/10' })).toHaveAttribute('aria-pressed', 'true');
    expect(
      screen.getByText("Buy-in 200–1,000, from each player's chip balance"),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Real chips, like the public tables. You have 50,000 to play with.'),
    ).toBeInTheDocument();

    await user.clear(name);
    await user.click(screen.getByRole('button', { name: 'Create table' }));
    expect(screen.getByText('Give your table a name')).toBeInTheDocument();

    await user.type(name, 'Poker night');
    await user.click(screen.getByRole('button', { name: '1/2' }));
    await user.click(screen.getByRole('button', { name: 'Fewer seats' }));
    await user.click(screen.getByRole('button', { name: 'Relaxed' }));
    expect(screen.getByText('No clock: take as long as you like')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Create table' }));

    const post = fetch.mock.calls.find(
      ([u, i]) => u === '/api/private-tables' && i?.method === 'POST',
    );
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({
      name: 'Poker night',
      levelId: 'micro',
      seats: 8,
      speed: 'relaxed',
    });
    expect(router.state.location.pathname).toBe('/tables/7');
  });

  it('points you to your table when you already host one', async () => {
    lobbyWith((url) => {
      if (url === '/api/private-tables/options') return json(200, privateOptions);
      if (url === '/api/private-tables') return json(200, [privateTable()]);
      return undefined;
    });
    renderApp('/private/new', validSession());

    expect(
      await screen.findByText(
        'You already have a private table open, Friday night. Close it to open another.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to your table' })).toHaveAttribute(
      'href',
      '/tables/7',
    );
    expect(screen.queryByLabelText('Table name')).not.toBeInTheDocument();
  });

  it('shows who invited you and joins the table', async () => {
    const fetch = lobbyWith((url, init) => {
      if (url === '/api/private-tables/invites/K7QM42') return json(200, invite());
      if (url === '/api/private-tables/invites/K7QM42/join' && init.method === 'POST')
        return json(200, privateTable({ id: 9, host: false }));
      return undefined;
    });
    const { user, router } = renderApp('/join/k7qm42', validSession());

    expect(await screen.findByText('invited you to a private table')).toBeInTheDocument();
    expect(screen.getByText('priya')).toBeInTheDocument();
    expect(screen.getByText('Blinds 5/10 · Turbo 15 s · buy-in 200–1,000')).toBeInTheDocument();
    expect(screen.getByText('2/6 seated')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Join table' }));
    expect(fetch.mock.calls.some(([u]) => u === '/api/private-tables/invites/K7QM42/join')).toBe(
      true,
    );
    expect(router.state.location.pathname).toBe('/tables/9');
  });

  it('goes straight to the table when you joined already, and says when an invite is dead', async () => {
    lobbyWith((url) => {
      if (url === '/api/private-tables/invites/K7QM42') return json(200, invite({ member: true }));
      if (url === '/api/private-tables/invites/OLD123')
        return json(404, { status: 404, detail: "This invite doesn't work anymore" });
      return undefined;
    });
    const { router } = renderApp('/join/K7QM42', validSession());
    expect(await screen.findByRole('link', { name: 'Go to the table' })).toHaveAttribute(
      'href',
      '/tables/9',
    );

    await router.navigate('/join/OLD123');
    expect(
      await screen.findByRole('heading', { name: "This invite doesn't work anymore" }),
    ).toBeInTheDocument();
  });

  it('brings a signed-out visitor back to the invite after signing in', async () => {
    lobbyWith((url) => {
      if (url === '/api/auth/login') return json(200, authResponse());
      if (url === '/api/private-tables/invites/K7QM42') return json(200, invite());
      return undefined;
    });
    const { user, router } = renderApp('/join/K7QM42');

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(
      screen.getByText(
        "You're invited to a private table. Sign in, or create an account, to join it.",
      ),
    ).toBeInTheDocument();
    await user.type(screen.getByLabelText('Username or email'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correct horse');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(
      await screen.findByRole('heading', { name: "Priya's kitchen table" }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/join/K7QM42');
  });
});
