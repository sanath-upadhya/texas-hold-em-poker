import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { json, mockFetch, renderApp } from '../../test/helpers';

const resetResponse = {
  resetId: '9c1d2e3f-0000-4000-8000-000000000003',
  email: 'a•••@example.com',
  expiresInSeconds: 600,
  resendInSeconds: 60,
};

describe('ForgotPasswordPage', () => {
  it('is linked from the sign-in page', async () => {
    const { user, router } = renderApp('/login');

    await user.click(screen.getByRole('link', { name: 'Forgot password?' }));

    expect(router.state.location.pathname).toBe('/forgot-password');
    expect(screen.getByRole('heading', { name: 'Forgot your password?' })).toBeInTheDocument();
  });

  it('sends the code and moves on to entering it', async () => {
    const fetch = mockFetch(() => json(202, resetResponse));
    const { user, router } = renderApp('/forgot-password');

    await user.type(screen.getByLabelText('Email'), ' alice@example.com ');
    await user.click(screen.getByRole('button', { name: 'Send code' }));

    expect(await screen.findByRole('heading', { name: 'Set a new password' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/forgot-password/reset');
    expect(fetch.mock.calls[0][0]).toBe('/api/auth/password-reset');
    expect(JSON.parse(String(fetch.mock.calls[0][1]?.body))).toEqual({
      email: 'alice@example.com',
    });
    expect(screen.getByText('a•••@example.com')).toBeInTheDocument();
  });

  it('checks the address before sending', async () => {
    const fetch = mockFetch(() => json(202, resetResponse));
    const { user } = renderApp('/forgot-password');

    await user.type(screen.getByLabelText('Email'), 'nope');
    await user.click(screen.getByRole('button', { name: 'Send code' }));

    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription(
      'Enter a valid email address',
    );
    expect(fetch).not.toHaveBeenCalled();
  });

  it('shows the wait when codes were requested too often', async () => {
    mockFetch(() =>
      json(429, {
        status: 429,
        detail: 'Please wait before requesting another code.',
        retryAfterSeconds: 42,
      }),
    );
    const { user } = renderApp('/forgot-password');

    await user.type(screen.getByLabelText('Email'), 'alice@example.com');
    await user.click(screen.getByRole('button', { name: 'Send code' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Please wait before requesting another code.',
    );
  });
});
