import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';

describe('LobbyPage', () => {
  it('shows the user and their current balance from /api/users/me', async () => {
    const fetch = mockFetch(() => json(200, { ...alice, chipBalance: 48_200 }));
    renderApp('/lobby', validSession());

    expect(await screen.findByText('48,200', { selector: '[aria-live]' })).toBeInTheDocument();
    expect(screen.getByText('alice')).toBeInTheDocument();
    expect(new Headers(fetch.mock.calls[0][1]?.headers).get('Authorization')).toBe(
      'Bearer saved-token',
    );
  });

  it('logs out back to the sign-in page', async () => {
    mockFetch(() => json(200, alice));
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
});
