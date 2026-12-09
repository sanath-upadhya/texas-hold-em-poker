import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, authResponse, json, mockFetch, renderApp } from '../../test/helpers';

describe('LoginPage', () => {
  it('signs in and lands in the lobby', async () => {
    const fetch = mockFetch((url) => {
      if (url.endsWith('/api/auth/login')) return json(200, authResponse());
      if (url.endsWith('/api/users/me')) return json(200, alice);
      return json(404, {});
    });
    const { user, router, services } = renderApp('/login');

    await user.type(screen.getByLabelText('Username or email'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correct-horse');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
    expect(services.auth.getState().token).toBe('token-123');
    expect(JSON.parse(String(fetch.mock.calls[0][1]?.body))).toEqual({
      login: 'alice',
      password: 'correct-horse',
    });
  });

  it('shows the server message for a wrong password', async () => {
    mockFetch(() => json(401, { status: 401, detail: 'Invalid username or password' }));
    const { user, router } = renderApp('/login');

    await user.type(screen.getByLabelText('Username or email'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'wrong-password');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid username or password');
    expect(router.state.location.pathname).toBe('/login');
  });

  it('shows how long to wait after too many failed attempts', async () => {
    mockFetch(() =>
      json(429, {
        status: 429,
        detail: 'Too many failed sign-in attempts. Try again in 15 minutes.',
        retryAfterSeconds: 900,
      }),
    );
    const { user, router } = renderApp('/login');

    await user.type(screen.getByLabelText('Username or email'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correct-horse');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Too many failed sign-in attempts. Try again in 15 minutes.',
    );
    expect(router.state.location.pathname).toBe('/login');
  });

  it('checks for empty fields before calling the server', async () => {
    const fetch = mockFetch(() => json(500, {}));
    const { user } = renderApp('/login');

    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(screen.getByLabelText('Username or email')).toHaveAccessibleDescription(
      'Enter your username or email',
    );
    expect(screen.getByLabelText('Password')).toHaveAttribute('aria-invalid', 'true');
    expect(fetch).not.toHaveBeenCalled();
  });

  it('shows a friendly message when the server is unreachable', async () => {
    mockFetch(() => {
      throw new TypeError('Failed to fetch');
    });
    const { user } = renderApp('/login');

    await user.type(screen.getByLabelText('Username or email'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correct-horse');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the server');
  });

  it('links to registration', async () => {
    const { user, router } = renderApp('/login');
    await user.click(screen.getByRole('link', { name: 'Create an account' }));
    expect(router.state.location.pathname).toBe('/register');
  });
});
