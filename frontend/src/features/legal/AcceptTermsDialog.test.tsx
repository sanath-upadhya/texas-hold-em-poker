import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

const notAccepted = { ...alice, termsAccepted: false };

describe('Accept terms dialog', () => {
  it('is not shown to an account that has accepted', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    renderApp('/lobby', validSession());
    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument();
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
  });

  it('asks an account from before the terms to accept, once', async () => {
    const fetch = mockFetch(
      withLobby((url, init) => {
        if (url === '/api/users/me/terms' && init.method === 'PUT') {
          return json(200, alice);
        }
        return json(200, notAccepted);
      }),
    );
    const { user } = renderApp('/lobby', validSession());

    const dialog = await screen.findByRole('alertdialog', { name: 'Please accept our Terms' });
    expect(dialog).toHaveAccessibleDescription(/confirm you're 18 or older/);
    await user.click(screen.getByRole('button', { name: "I'm 18 or older and agree" }));

    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    expect(
      fetch.mock.calls.some(([u, i]) => u === '/api/users/me/terms' && i?.method === 'PUT'),
    ).toBe(true);
  });

  it('lets the player sign out instead', async () => {
    mockFetch(withLobby(() => json(200, notAccepted)));
    const { user, services, router } = renderApp('/lobby', validSession());

    await screen.findByRole('alertdialog');
    await user.click(screen.getByRole('button', { name: 'Sign out' }));

    expect(services.auth.getState().token).toBeNull();
    expect(router.state.location.pathname).toBe('/login');
  });

  it('is shown on other signed-in pages too', async () => {
    mockFetch(withLobby(() => json(200, notAccepted)));
    renderApp('/rules', validSession());
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument();
  });
});
