import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { AnalyticsSummaryResponse } from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

const analyst: typeof alice = { ...alice, role: 'ANALYTICS' };

function summary(days: number): AnalyticsSummaryResponse {
  const daily = Array.from({ length: days }, (_, i) => {
    const date = new Date(Date.UTC(2026, 11, 5 - (days - 1 - i)));
    return {
      date: date.toISOString().slice(0, 10),
      signUps: i + 1,
      activePlayers: 10 + i,
      handsPlayed: 100 + i,
      deletions: i % 3,
      inviteSignUps: i % 2,
    };
  });
  return {
    days,
    timeZone: 'Europe/London',
    from: daily[0].date,
    to: daily[days - 1].date,
    registered: 1_580,
    deleted: 37,
    signUps: 400,
    deletions: 12,
    deletionsByAdmin: 2,
    activePlayers: 428,
    handsPlayed: 61_212,
    invites: { signUps: 100, paid: 30, chipsPaid: 60_000, notPaid: 4, heldNow: 2 },
    playingNow: 64,
    tablesInPlay: 11,
    updatedAt: '2026-12-05T13:05:00Z',
    daily,
  };
}

function staffFetch(user = analyst) {
  return mockFetch(
    withLobby((url) => {
      const days = /\/api\/analytics\/summary\?days=(\d+)/.exec(url);
      if (days) return json(200, summary(Number(days[1])));
      return json(200, user);
    }),
  );
}

describe('Analytics', () => {
  beforeEach(() => localStorage.clear());

  it('has a tab for analytics staff that opens the last 30 days', async () => {
    const fetch = staffFetch();
    const { user, router } = renderApp('/lobby', validSession());

    // Only the wide-screen row of tabs has it.
    const tabs = await screen.findAllByRole('link', { name: 'Analytics' });
    expect(tabs).toHaveLength(1);
    await user.click(tabs[0]);

    expect(router.state.location.pathname).toBe('/analytics');
    expect(await screen.findByRole('heading', { name: 'Analytics' })).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: '30 days' })).toBeChecked();
    expect(await screen.findByText('61,212')).toBeInTheDocument();
    expect(screen.getByText('+400 in 30 days · 1,543 still active')).toBeInTheDocument();
    expect(screen.getByText('12 in 30 days: 10 by the player, 2 by an admin')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /Deletions per day, 30 days/ })).toBeInTheDocument();
    expect(screen.getByText('seated at 11 tables')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /Sign-ups per day, 30 days/ })).toBeInTheDocument();
    expect(screen.getByText('25% of 400 sign-ups in 30 days')).toBeInTheDocument();
    expect(
      screen.getByText('60,000 chips in 30 days · 2 held now · 4 not paid'),
    ).toBeInTheDocument();
    const call = fetch.mock.calls.map(([url]) => String(url)).find((u) => u.includes('analytics'));
    expect(call).toMatch(/^\/api\/analytics\/summary\?days=30&tz=[\w%]+/);
  });

  it('switches the range', async () => {
    const fetch = staffFetch();
    const { user, router } = renderApp('/analytics', validSession());

    await user.click(await screen.findByRole('radio', { name: '7 days' }));

    expect(router.state.location.search).toBe('?days=7');
    expect(await screen.findByText('+400 in 7 days · 1,543 still active')).toBeInTheDocument();
    expect(fetch.mock.calls.some(([url]) => String(url).includes('days=7'))).toBe(true);
  });

  it('shows a chart as a table, newest day first', async () => {
    staffFetch();
    const { user } = renderApp('/analytics?days=7', validSession());

    const chart = await screen.findByRole('region', { name: 'Sign-ups per day' });
    await user.click(within(chart).getByRole('button', { name: 'Show table' }));

    const rows = within(within(chart).getByRole('table')).getAllByRole('row');
    expect(rows).toHaveLength(8);
    expect(rows[0]).toHaveTextContent('From invites');
    expect(rows[1]).toHaveTextContent('Dec 57');
    expect(rows[7]).toHaveTextContent('Nov 291');
    await user.click(within(chart).getByRole('button', { name: 'Show chart' }));
    expect(within(chart).queryByRole('table')).not.toBeInTheDocument();
  });

  it('is open to admins too', async () => {
    staffFetch({ ...alice, role: 'ADMIN' });
    renderApp('/analytics', validSession());

    expect(await screen.findByRole('heading', { name: 'Analytics' })).toBeInTheDocument();
  });

  it('sends players back to the lobby and shows them no tab', async () => {
    const fetch = staffFetch(alice);
    const { router } = renderApp('/analytics', validSession());

    expect(await screen.findByRole('heading', { name: /lobby/i })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
    expect(screen.queryByRole('link', { name: 'Analytics' })).not.toBeInTheDocument();
    expect(fetch.mock.calls.some(([url]) => String(url).includes('/api/analytics'))).toBe(false);
  });

  it('gives staff a role badge and a way to Analytics on the profile page', async () => {
    staffFetch();
    const { user, router } = renderApp('/profile', validSession());

    const details = await screen.findByRole('region', { name: 'Your details' });
    expect(within(details).getByText('Role')).toBeInTheDocument();
    expect(within(details).getByText('Analytics')).toBeInTheDocument();
    const tools = screen.getByRole('region', { name: 'Staff tools' });
    await user.click(within(tools).getByRole('link', { name: 'Open Analytics' }));

    expect(router.state.location.pathname).toBe('/analytics');
  });

  it("shows players' profiles without staff parts", async () => {
    staffFetch(alice);
    renderApp('/profile', validSession());

    const details = await screen.findByRole('region', { name: 'Your details' });
    expect(within(details).queryByText('Role')).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Staff tools' })).not.toBeInTheDocument();
  });
});
