import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';
import { detail, list, stats, summary } from '../../test/historyFixtures';

describe('Hand history', () => {
  beforeEach(() => localStorage.clear());

  it('has its own tab and lists your hands with totals', async () => {
    mockFetch(
      withLobby((url) => {
        if (url === '/api/hands/stats') return json(200, stats);
        if (url === '/api/hands?size=20') return json(200, list([summary()]));
        return json(200, alice);
      }),
    );
    const { user, router } = renderApp('/lobby', validSession());

    // Desktop and phone each have a row of tabs.
    await user.click((await screen.findAllByRole('link', { name: 'History' }))[0]);

    expect(await screen.findByRole('heading', { name: 'Hand history' })).toBeInTheDocument();
    expect(await screen.findByText('128')).toBeInTheDocument();
    expect(screen.getByText('+4,820')).toBeInTheDocument();
    const row = await screen.findByRole('link', { name: /Won at showdown/ });
    expect(row).toHaveTextContent('Pair of Kings');
    expect(row).toHaveTextContent('Main Street · 5/10');
    expect(row).toHaveTextContent('+675');

    await user.click(row);
    expect(router.state.location.pathname).toBe('/history/hands/1284');
  });

  it('loads older hands on request', async () => {
    const fetch = mockFetch((url) => {
      if (url === '/api/hands/stats') return json(200, stats);
      if (url === '/api/hands?size=20') return json(200, list([summary()], true));
      if (url === '/api/hands?size=20&before=1284')
        return json(200, list([summary({ id: 1283, result: 'FOLDED', foldedOn: 'TURN' })]));
      return json(200, alice);
    });
    const { user } = renderApp('/history', validSession());

    await user.click(await screen.findByRole('button', { name: 'Show older hands' }));

    expect(await screen.findByRole('link', { name: /Folded/ })).toHaveTextContent('On the turn');
    expect(screen.queryByRole('button', { name: 'Show older hands' })).not.toBeInTheDocument();
    expect(fetch.mock.calls.map((c) => c[0])).toContain('/api/hands?size=20&before=1284');
  });

  it('points to the lobby when there are no hands yet', async () => {
    mockFetch((url) => {
      if (url === '/api/hands/stats')
        return json(200, { handsPlayed: 0, handsWon: 0, netResult: 0 });
      if (url.startsWith('/api/hands')) return json(200, list([]));
      return json(200, alice);
    });
    renderApp('/history', validSession());

    expect(await screen.findByText(/No hands yet/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to the lobby' })).toBeInTheDocument();
  });

  it('replays a hand without showing cards that stayed hidden', async () => {
    mockFetch((url) => {
      if (url === '/api/hands/1284') return json(200, detail());
      return json(200, alice);
    });
    renderApp('/history/hands/1284', validSession());

    expect(
      await screen.findByRole('heading', { name: 'Main Street · Hand #1,284' }),
    ).toBeInTheDocument();
    expect(screen.getByText(/Blinds 5\/10 · Normal/)).toBeInTheDocument();

    const players = screen.getByRole('region', { name: 'Players' });
    expect(within(players).getByRole('group', { name: "alice's cards" })).toBeInTheDocument();
    expect(within(players).getAllByRole('group', { name: 'Cards not shown' })).toHaveLength(2);
    expect(within(players).getByText('Deleted player')).toBeInTheDocument();
    expect(within(players).getByText(/Mucked at showdown/)).toBeInTheDocument();
    expect(within(players).getByText(/Folded before the flop/)).toBeInTheDocument();

    const action = screen.getByRole('region', { name: 'Action' });
    expect(within(action).getByText('raises to 35')).toBeInTheDocument();
    expect(within(action).getByText('posts big blind 10')).toBeInTheDocument();
    expect(within(action).getByText('mucks')).toBeInTheDocument();
    expect(
      within(action).getByText('wins 195 from the pot with Pair of Kings'),
    ).toBeInTheDocument();

    expect(screen.getByRole('link', { name: 'Older hand' })).toHaveAttribute(
      'href',
      '/history/hands/1283',
    );
    expect(screen.queryByRole('link', { name: 'Newer hand' })).not.toBeInTheDocument();
  });

  it('opens your latest hand from /history/latest', async () => {
    mockFetch((url) => {
      if (url === '/api/hands?size=1') return json(200, list([summary()]));
      if (url === '/api/hands/1284') return json(200, detail());
      return json(200, alice);
    });
    renderApp('/history/latest', validSession());

    expect(
      await screen.findByRole('heading', { name: 'Main Street · Hand #1,284' }),
    ).toBeInTheDocument();
  });

  it('says so when the hand is not yours', async () => {
    mockFetch((url) => {
      if (url === '/api/hands/99')
        return json(404, { status: 404, detail: 'Hand not found', title: 'Not Found' });
      return json(200, alice);
    });
    renderApp('/history/hands/99', validSession());

    expect(await screen.findByText('Hand not found')).toBeInTheDocument();
  });
  it('lists practice hands behind the switch, without the totals', async () => {
    const fetch = mockFetch((url) => {
      if (url === '/api/hands/stats') return json(200, stats);
      if (url === '/api/hands?size=20') return json(200, list([summary()]));
      if (url === '/api/hands?size=20&source=practice')
        return json(
          200,
          list([summary({ id: -7, tableName: 'Practice', practice: true, netResult: -60 })]),
        );
      return json(200, alice);
    });
    const { user, router } = renderApp('/history', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Practice' }));

    const row = await screen.findByRole('link', { name: /Practice table/ });
    expect(row).toHaveTextContent('−60');
    expect(screen.queryByText('Hands played')).not.toBeInTheDocument();
    expect(router.state.location.search).toBe('?source=practice');
    expect(fetch.mock.calls.map((c) => c[0])).toContain('/api/hands?size=20&source=practice');
    await user.click(row);
    expect(router.state.location.pathname).toBe('/history/hands/-7');
  });
});
