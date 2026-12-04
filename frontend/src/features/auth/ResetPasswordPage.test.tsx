import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { alice, authResponse, json, mockFetch, renderApp, withLobby } from '../../test/helpers';

const RESET_ID = '9c1d2e3f-0000-4000-8000-000000000003';

function storeReset(overrides: { expiresAt?: number; resendAt?: number } = {}) {
  sessionStorage.setItem(
    'holdem.pendingPasswordReset',
    JSON.stringify({
      resetId: RESET_ID,
      email: 'a•••@example.com',
      expiresAt: Date.now() + 600_000,
      resendAt: Date.now() + 60_000,
      ...overrides,
    }),
  );
}

const digitBoxes = () => screen.getAllByRole('textbox', { name: /Digit \d of 6/ });

async function fill(
  user: ReturnType<typeof renderApp>['user'],
  code: string,
  password: string,
  confirm = password,
) {
  await user.click(digitBoxes()[0]);
  await user.keyboard(code);
  await user.type(screen.getByLabelText('New password'), password);
  await user.type(screen.getByLabelText('Confirm new password'), confirm);
  await user.click(screen.getByRole('button', { name: 'Reset password' }));
}

describe('ResetPasswordPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('sends people without a pending reset back to step 1', () => {
    const { router } = renderApp('/forgot-password/reset');
    expect(router.state.location.pathname).toBe('/forgot-password');
  });

  it('sets the new password, signs in and opens the lobby', async () => {
    storeReset();
    const fetch = mockFetch(
      withLobby((url) =>
        url.endsWith('/password-reset/confirm') ? json(200, authResponse()) : json(200, alice),
      ),
    );
    const { user, router, services } = renderApp('/forgot-password/reset');

    await fill(user, '482913', 'battery-staple');

    await screen.findByRole('heading', { name: 'Lobby' });
    expect(router.state.location.pathname).toBe('/lobby');
    expect(services.auth.getState().token).toBe('token-123');
    expect(JSON.parse(String(fetch.mock.calls[0][1]?.body))).toEqual({
      resetId: RESET_ID,
      code: '482913',
      newPassword: 'battery-staple',
    });
    expect(sessionStorage.getItem('holdem.pendingPasswordReset')).toBeNull();
  });

  it('checks the code and passwords before sending', async () => {
    storeReset();
    const fetch = mockFetch(() => json(200, authResponse()));
    const { user } = renderApp('/forgot-password/reset');

    await fill(user, '48', 'battery-staple', 'battery-stapler');

    expect(screen.getByText('Enter the 6-digit code from the email')).toBeInTheDocument();
    expect(screen.getByLabelText('Confirm new password')).toHaveAccessibleDescription(
      "Passwords don't match",
    );
    expect(fetch).not.toHaveBeenCalled();
  });

  it('says how many attempts are left after a wrong code and keeps the passwords', async () => {
    storeReset();
    mockFetch(() => json(400, { status: 400, detail: 'Incorrect code.', attemptsRemaining: 3 }));
    const { user } = renderApp('/forgot-password/reset');

    await fill(user, '111111', 'battery-staple');

    expect(await screen.findByRole('alert')).toHaveTextContent('Incorrect code. 3 attempts left.');
    expect(
      digitBoxes()
        .map((box) => (box as HTMLInputElement).value)
        .join(''),
    ).toBe('');
    expect(screen.getByLabelText('New password')).toHaveValue('battery-staple');
  });

  it('after the last wrong attempt, offers to start again', async () => {
    storeReset();
    mockFetch(() =>
      json(400, {
        status: 400,
        detail: 'Too many incorrect codes. Please start again.',
        attemptsRemaining: 0,
      }),
    );
    const { user } = renderApp('/forgot-password/reset');

    await fill(user, '111111', 'battery-staple');

    expect(await screen.findByRole('alert')).toHaveTextContent('Please start again.');
    expect(screen.getByRole('link', { name: 'Start again' })).toHaveAttribute(
      'href',
      '/forgot-password',
    );
    expect(sessionStorage.getItem('holdem.pendingPasswordReset')).toBeNull();
  });

  it('shows the expired state and lets you resend', async () => {
    storeReset({ expiresAt: Date.now() - 1000, resendAt: Date.now() - 1000 });
    const fetch = mockFetch(() =>
      json(202, {
        resetId: RESET_ID,
        email: 'a•••@example.com',
        expiresInSeconds: 600,
        resendInSeconds: 60,
      }),
    );
    const { user } = renderApp('/forgot-password/reset');

    expect(
      screen.getByText('This code has expired. Send a new one to continue.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reset password' })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Resend code' }));

    expect(await screen.findByRole('status')).toHaveTextContent('We sent a new code.');
    expect(fetch.mock.calls[0][0]).toBe('/api/auth/password-reset/resend');
    expect(screen.getByRole('button', { name: 'Reset password' })).toBeEnabled();
  });
});
