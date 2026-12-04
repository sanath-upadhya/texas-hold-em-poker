import { act, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import {
  alice,
  authResponse,
  json,
  mockFetch,
  renderApp,
  validSession,
  withLobby,
} from '../test/helpers';

async function signIn(user: ReturnType<typeof renderApp>['user']) {
  await user.type(screen.getByLabelText('Username or email'), 'alice');
  await user.type(screen.getByLabelText('Password'), 'correct-horse');
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('route guards', () => {
  it('sends signed-out visitors to sign in, then to the lobby (not the page they asked for)', async () => {
    mockFetch(
      withLobby((url) => (url.endsWith('/login') ? json(200, authResponse()) : json(200, alice))),
    );
    const { user, router } = renderApp('/profile');

    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');

    await signIn(user);

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
  });

  it('logging out on another page and back in lands in the lobby', async () => {
    mockFetch(
      withLobby((url) => (url.endsWith('/login') ? json(200, authResponse()) : json(200, alice))),
    );
    const { user, router } = renderApp('/rules', validSession());

    await user.click(await screen.findByRole('button', { name: 'Log out' }));
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    await signIn(user);

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
  });

  it('Back after signing in does not return to the sign-in page', async () => {
    mockFetch(
      withLobby((url) => (url.endsWith('/login') ? json(200, authResponse()) : json(200, alice))),
    );
    const { user, router } = renderApp(['/terms', '/login']);
    await signIn(user);
    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();

    // The sign-in page was replaced, so Back goes to the page before it.
    await act(() => router.navigate(-1));
    expect(router.state.location.pathname).toBe('/terms');
  });

  it('Back after logging out does not show signed-in pages', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { user, router } = renderApp(['/lobby', '/rules'], validSession());

    await user.click(await screen.findByRole('button', { name: 'Log out' }));
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();

    await act(() => router.navigate(-1));
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Lobby' })).not.toBeInTheDocument();
  });

  it('skips sign-in for users who are already signed in', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { router } = renderApp('/login', validSession());

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
  });

  it('redirects unknown paths to the lobby (and so to sign-in when signed out)', () => {
    const { router } = renderApp('/no-such-page');
    expect(router.state.location.pathname).toBe('/login');
  });
});
