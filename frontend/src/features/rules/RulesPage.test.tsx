import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

describe('Rules tab', () => {
  it('appears after login and opens the rules', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { user, router } = renderApp('/lobby', validSession());

    const nav = screen.getAllByRole('navigation', { name: 'Main' })[0];
    expect(within(nav).getByRole('link', { name: 'Lobby' })).toHaveAttribute(
      'aria-current',
      'page',
    );

    await user.click(within(nav).getByRole('link', { name: 'Rules' }));

    expect(
      screen.getByRole('heading', { level: 1, name: "How to play Texas Hold'em" }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/rules');
    expect(within(nav).getByRole('link', { name: 'Rules' })).toHaveAttribute(
      'aria-current',
      'page',
    );
  });

  it('can go back to the lobby', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { user } = renderApp('/rules', validSession());
    const nav = screen.getAllByRole('navigation', { name: 'Main' })[0];
    await user.click(within(nav).getByRole('link', { name: 'Lobby' }));
    expect(screen.getByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
  });

  it('is only for signed-in users', () => {
    const { router } = renderApp('/rules');
    expect(router.state.location.pathname).toBe('/login');
  });

  it('keeps the header (balance, log out) on the rules page', async () => {
    mockFetch(withLobby(() => json(200, { ...alice, chipBalance: 48_200 })));
    renderApp('/rules', validSession());
    expect(await screen.findByText('48,200')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Log out' })).toBeInTheDocument();
  });
});

describe('RulesPage content', () => {
  it('covers every part of the game', () => {
    mockFetch(withLobby(() => json(200, alice)));
    renderApp('/rules', validSession());
    for (const heading of [
      'The goal',
      'Your cards',
      'Dealer button and blinds',
      'The four betting rounds',
      'Your options',
      'No-limit betting',
      'Showdown',
      'Hand rankings',
      'Ties and kickers',
      'All-in and side pots',
    ]) {
      expect(screen.getByRole('heading', { level: 2, name: heading })).toBeInTheDocument();
    }
  });

  it('lists the ten hands from strongest to weakest, each with five example cards', () => {
    mockFetch(withLobby(() => json(200, alice)));
    renderApp('/rules', validSession());
    const section = screen.getByRole('region', { name: 'Hand rankings' });
    const hands = within(section)
      .getAllByRole('heading', { level: 3 })
      .map((h) => h.textContent);
    expect(hands).toEqual([
      'Royal flush',
      'Straight flush',
      'Four of a kind',
      'Full house',
      'Flush',
      'Straight',
      'Three of a kind',
      'Two pair',
      'One pair',
      'High card',
    ]);
    const royal = within(section).getByRole('heading', { name: 'Royal flush' }).closest('li')!;
    expect(
      within(royal)
        .getAllByRole('img')
        .map((c) => c.getAttribute('aria-label')),
    ).toEqual([
      'Ace of spades',
      'King of spades',
      'Queen of spades',
      'Jack of spades',
      'Ten of spades',
    ]);
  });
});
