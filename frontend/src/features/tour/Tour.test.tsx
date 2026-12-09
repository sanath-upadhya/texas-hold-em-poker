import { screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

/** A player who just signed up: no tours seen yet. */
const newbie = { ...alice, chipBalance: 50_000, toursSeen: [] as string[] };

function mockServer(user = newbie) {
  return mockFetch(
    withLobby((url, init) => {
      if (url === '/api/users/me/tours/lobby' && init.method === 'PUT') {
        return json(200, { ...user, toursSeen: [...user.toursSeen, 'lobby'] });
      }
      if (url === '/api/users/me/top-up') {
        return json(200, {
          available: false,
          amount: 0,
          totalChips: user.chipBalance,
          threshold: 1_000,
          topUpTo: 10_000,
          nextTopUpAt: null,
        });
      }
      return json(200, user);
    }),
  );
}

const markedSeen = (fetch: ReturnType<typeof mockFetch>) =>
  fetch.mock.calls.filter(
    ([url, init]) => url === '/api/users/me/tours/lobby' && init?.method === 'PUT',
  ).length;

describe('guided tour', () => {
  beforeEach(() => localStorage.clear());

  it('offers a new player the lobby tour, and Not now remembers it', async () => {
    const fetch = mockServer();
    const { user } = renderApp('/lobby', validSession());

    const dialog = await screen.findByRole('dialog', { name: 'Take a quick tour?' });
    expect(dialog).toHaveTextContent('Welcome, alice');
    expect(dialog).toHaveTextContent('You have 50,000 play chips to start with.');

    await user.click(screen.getByRole('button', { name: 'Not now' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => expect(markedSeen(fetch)).toBe(1));
  });

  it('walks through the lobby step by step', async () => {
    const fetch = mockServer();
    const { user } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('button', { name: 'Show me around' }));

    const chipsStep = await screen.findByRole('dialog', { name: 'Your chips' });
    expect(chipsStep).toHaveTextContent(/^Your chips1 of \d+/);
    expect(chipsStep).toHaveTextContent('Below 1,000 in all, you can top back up to 10,000');
    expect(screen.getByTestId('tour-spotlight')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Back' })).not.toBeInTheDocument();

    // No tables and one speed in this lobby: those steps are left out.
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(await screen.findByRole('dialog', { name: 'Private tables' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Back' }));
    expect(await screen.findByRole('dialog', { name: 'Your chips' })).toBeInTheDocument();
    expect(markedSeen(fetch)).toBe(0);

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => expect(markedSeen(fetch)).toBe(1));
  });

  it('ends with Done on the last step', async () => {
    const fetch = mockServer();
    const { user } = renderApp('/lobby', validSession());
    await user.click(await screen.findByRole('button', { name: 'Show me around' }));
    await screen.findByRole('dialog', { name: 'Your chips' });

    while (!screen.queryByRole('button', { name: 'Done' })) {
      await user.click(screen.getByRole('button', { name: 'Next' }));
    }
    expect(screen.getByRole('dialog', { name: 'Need this again?' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Skip tour' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Done' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => expect(markedSeen(fetch)).toBe(1));
  });

  it("doesn't start by itself for a player who has seen it, but ? starts it", async () => {
    mockServer(alice);
    const { user } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('button', { name: 'Tour this page' }));

    // Straight to the first step, no welcome card.
    expect(await screen.findByRole('dialog', { name: 'Your chips' })).toBeInTheDocument();
    expect(screen.queryByText('Take a quick tour?')).not.toBeInTheDocument();
  });

  it('has no ? button on pages without a tour', async () => {
    mockServer(alice);
    renderApp('/leaderboard', validSession());

    expect((await screen.findAllByRole('link', { name: 'Lobby' })).length).toBeGreaterThan(0);
    expect(screen.queryByRole('button', { name: 'Tour this page' })).not.toBeInTheDocument();
  });

  it("starts a tour from the profile's Help card", async () => {
    mockServer(alice);
    const { user, router } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('button', { name: 'Lobby tour' }));

    expect(router.state.location.pathname).toBe('/lobby');
    expect(await screen.findByRole('dialog', { name: 'Your chips' })).toBeInTheDocument();
  });

  it('ends the tour when the player leaves the page', async () => {
    const fetch = mockServer(alice);
    const { user, router } = renderApp('/lobby', validSession());
    await user.click(await screen.findByRole('button', { name: 'Tour this page' }));
    await screen.findByRole('dialog', { name: 'Your chips' });

    await router.navigate('/history');

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(markedSeen(fetch)).toBe(1));
  });
});
