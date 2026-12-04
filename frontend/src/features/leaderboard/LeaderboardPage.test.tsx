import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { LeaderboardEntryResponse, LeaderboardResponse } from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

function entry(rank: number, overrides: Partial<LeaderboardEntryResponse> = {}) {
  return {
    rank,
    name: `player${rank}`,
    avatar: 'OWL',
    deleted: false,
    you: false,
    netChips: 10_000 - rank * 100,
    handsPlayed: 200 - rank,
    handsWon: 50 - rank,
    ...overrides,
  } satisfies LeaderboardEntryResponse;
}

function board(
  entries: LeaderboardEntryResponse[],
  you: LeaderboardEntryResponse | null,
  period: LeaderboardResponse['period'] = 'WEEK',
) {
  return {
    period,
    startsAt: period === 'ALL' ? null : '2026-11-30T00:00:00Z',
    endsAt: period === 'ALL' ? null : '2026-12-07T00:00:00Z',
    entries,
    you,
  };
}

describe('Leaderboard', () => {
  beforeEach(() => localStorage.clear());

  it('has its own tab and ranks players for this week', async () => {
    const me = entry(4, { name: 'alice', avatar: 'FOX', you: true, netChips: 3_240 });
    mockFetch(
      withLobby((url) => {
        if (url === '/api/leaderboard?period=week')
          return json(200, board([entry(1), entry(2), entry(3), me, entry(5)], me));
        return json(200, alice);
      }),
    );
    const { user, router } = renderApp('/lobby', validSession());

    // Desktop and phone each have a row of tabs.
    await user.click((await screen.findAllByRole('link', { name: 'Leaderboard' }))[0]);

    expect(router.state.location.pathname).toBe('/leaderboard');
    expect(await screen.findByRole('heading', { name: 'Leaderboard' })).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'This week' })).toBeChecked();
    expect(screen.getByRole('region', { name: 'Your spot' })).toHaveTextContent(
      '#4 this week · 196 hands',
    );
    const top = screen.getByRole('list', { name: 'Top three' });
    expect(within(top).getAllByRole('listitem')).toHaveLength(3);
    expect(top).toHaveTextContent('player1');
    expect(top).toHaveTextContent('+9,900');
    const rows = within(screen.getByRole('region', { name: 'Rankings' })).getAllByRole('listitem');
    expect(rows[0]).toHaveTextContent('alice');
    expect(rows[0]).toHaveTextContent('YOU');
    expect(rows[0]).toHaveTextContent('+3,240');
    expect(rows[1]).toHaveTextContent('player5');
    expect(screen.getByText(/^Starts over /)).toBeInTheDocument();
  });

  it('switches period and shows your line below the top 50', async () => {
    const me = entry(63, { name: 'alice', you: true, netChips: -1_840 });
    const fetch = mockFetch((url) => {
      if (url === '/api/leaderboard?period=week') return json(200, board([entry(1)], null));
      if (url === '/api/leaderboard?period=all')
        return json(200, board([entry(1), entry(2), entry(3), entry(4)], me, 'ALL'));
      return json(200, alice);
    });
    const { user, router } = renderApp('/leaderboard', validSession());

    await user.click(await screen.findByRole('radio', { name: 'All time' }));

    expect(await screen.findByRole('region', { name: 'Your rank' })).toHaveTextContent('−1,840');
    expect(screen.getByRole('radio', { name: 'All time' })).toBeChecked();
    expect(screen.getByRole('region', { name: 'Your spot' })).toHaveTextContent('#63 of all time');
    expect(screen.getByText('Every hand since the tables opened')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?period=all');
    expect(fetch.mock.calls.map((c) => c[0])).toContain('/api/leaderboard?period=all');
  });

  it('shows deleted accounts as Deleted player', async () => {
    mockFetch((url) => {
      if (url.startsWith('/api/leaderboard'))
        return json(
          200,
          board(
            [entry(1, { name: 'Deleted player', deleted: true, avatar: null as never })],
            null,
            'MONTH',
          ),
        );
      return json(200, alice);
    });
    renderApp('/leaderboard?period=month', validSession());

    const top = await screen.findByRole('list', { name: 'Top three' });
    expect(top).toHaveTextContent('Deleted player');
    expect(screen.getByRole('region', { name: 'Your spot' })).toHaveTextContent(
      'Not ranked this month yet',
    );
  });

  it('points to the lobby when nobody has played yet', async () => {
    mockFetch((url) => {
      if (url.startsWith('/api/leaderboard')) return json(200, board([], null));
      return json(200, alice);
    });
    renderApp('/leaderboard', validSession());

    expect(await screen.findByText(/No hands played this week yet/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to the lobby' })).toHaveAttribute('href', '/lobby');
  });
});
