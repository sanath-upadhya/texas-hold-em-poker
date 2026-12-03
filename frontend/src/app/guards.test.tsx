import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, authResponse, json, mockFetch, renderApp, validSession } from '../test/helpers';

describe('route guards', () => {
  it('sends signed-out visitors to sign in, then back where they were going', async () => {
    mockFetch((url) => (url.endsWith('/login') ? json(200, authResponse()) : json(200, alice)));
    const { user, router } = renderApp('/lobby');

    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');

    await user.type(screen.getByLabelText('Username or email'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correct-horse');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
  });

  it('skips sign-in for users who are already signed in', async () => {
    mockFetch(() => json(200, alice));
    const { router } = renderApp('/login', validSession());

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
  });

  it('redirects unknown paths to the lobby (and so to sign-in when signed out)', () => {
    const { router } = renderApp('/no-such-page');
    expect(router.state.location.pathname).toBe('/login');
  });
});
