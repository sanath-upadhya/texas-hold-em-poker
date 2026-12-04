import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import {
  alice,
  authResponse,
  json,
  mockFetch,
  pendingResponse,
  renderApp,
  storePending,
  withLobby,
} from '../../test/helpers';

const digitBoxes = () => screen.getAllByRole('textbox', { name: /Digit \d of 6/ });

describe('VerifyEmailPage', () => {
  it('sends people without a pending registration back to register', () => {
    const { router } = renderApp('/register/verify');
    expect(router.state.location.pathname).toBe('/register');
  });

  it('verifies as soon as six digits are typed and opens the lobby', async () => {
    storePending();
    const fetch = mockFetch(
      withLobby((url) =>
        url.endsWith('/register/verify') ? json(201, authResponse()) : json(200, alice),
      ),
    );
    const { user, router, services } = renderApp('/register/verify');

    await user.click(digitBoxes()[0]);
    await user.keyboard('482913');

    expect(await screen.findByRole('status')).toHaveTextContent('Welcome, alice!');
    expect(router.state.location.pathname).toBe('/lobby');
    expect(services.auth.getState().token).toBe('token-123');
    expect(JSON.parse(String(fetch.mock.calls[0][1]?.body))).toEqual({
      registrationId: '7b0c2d4e-0000-4000-8000-000000000002',
      code: '482913',
    });
    expect(sessionStorage.getItem('holdem.pendingRegistration')).toBeNull();
  });

  it('accepts a pasted code', async () => {
    storePending();
    const fetch = mockFetch(
      withLobby((url) =>
        url.endsWith('/register/verify') ? json(201, authResponse()) : json(200, alice),
      ),
    );
    const { user } = renderApp('/register/verify');

    await user.click(digitBoxes()[0]);
    await user.paste('Your code: 482 913');

    await screen.findByRole('heading', { name: 'Lobby' });
    expect(JSON.parse(String(fetch.mock.calls[0][1]?.body)).code).toBe('482913');
  });

  it('Backspace on an empty box goes back one', async () => {
    storePending();
    mockFetch(() => json(500, {}));
    const { user } = renderApp('/register/verify');

    await user.click(digitBoxes()[0]);
    await user.keyboard('12');
    await user.keyboard('{Backspace}');
    expect(digitBoxes().map((b) => (b as HTMLInputElement).value)).toEqual([
      '1',
      '',
      '',
      '',
      '',
      '',
    ]);
  });

  it('says how many attempts are left after a wrong code and clears the boxes', async () => {
    storePending();
    mockFetch(() => json(400, { status: 400, detail: 'Incorrect code.', attemptsRemaining: 4 }));
    const { user } = renderApp('/register/verify');

    await user.click(digitBoxes()[0]);
    await user.keyboard('000000');

    expect(await screen.findByRole('alert')).toHaveTextContent('Incorrect code. 4 attempts left.');
    expect(digitBoxes().every((b) => (b as HTMLInputElement).value === '')).toBe(true);
    expect(digitBoxes()[0]).toHaveAttribute('aria-invalid', 'true');
  });

  it('after the last wrong attempt, offers to register again', async () => {
    storePending();
    mockFetch(() =>
      json(400, {
        status: 400,
        detail: 'Too many incorrect codes. Please register again.',
        attemptsRemaining: 0,
      }),
    );
    const { user } = renderApp('/register/verify');

    await user.click(digitBoxes()[0]);
    await user.keyboard('000000');

    expect(await screen.findByRole('alert')).toHaveTextContent('Too many incorrect codes.');
    expect(screen.getByRole('link', { name: 'Register again' })).toHaveAttribute(
      'href',
      '/register',
    );
    expect(screen.queryAllByRole('textbox')).toHaveLength(0);
    expect(sessionStorage.getItem('holdem.pendingRegistration')).toBeNull();
  });

  it('shows the countdown, and the expired state when time is up', () => {
    storePending({ expiresAt: Date.now() + 125_000 });
    renderApp('/register/verify');
    expect(screen.getByText(/Code expires in 2:0[45]/)).toBeInTheDocument();
  });

  it('disables entry once the code has expired and lets you resend', async () => {
    storePending({ expiresAt: Date.now() - 1000, resendAt: Date.now() - 1000 });
    const fetch = mockFetch(() => json(202, pendingResponse()));
    const { user } = renderApp('/register/verify');

    expect(
      screen.getByText('This code has expired. Send a new one to continue.'),
    ).toBeInTheDocument();
    expect(digitBoxes()[0]).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Resend code' }));

    expect(await screen.findByRole('status')).toHaveTextContent(
      'We sent a new code. The previous code no longer works.',
    );
    expect(String(fetch.mock.calls[0][0])).toMatch(/\/api\/auth\/register\/resend$/);
    expect(digitBoxes()[0]).toBeEnabled();
    expect(screen.getByText(/Code expires in (10:0\d|9:59)/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Resend code in/ })).toBeDisabled();
  });

  it('treats a 410 from the server as expired', async () => {
    storePending();
    mockFetch(() =>
      json(410, { status: 410, detail: 'This code has expired. Request a new one.' }),
    );
    const { user } = renderApp('/register/verify');

    await user.click(digitBoxes()[0]);
    await user.keyboard('123456');

    expect(
      await screen.findByText('This code has expired. Send a new one to continue.'),
    ).toBeInTheDocument();
  });

  it('keeps Resend disabled during the cooldown', () => {
    storePending({ resendAt: Date.now() + 42_000 });
    renderApp('/register/verify');
    expect(screen.getByRole('button', { name: /Resend code in 0:4[12]/ })).toBeDisabled();
  });

  it('shows the server wait time when resending too often', async () => {
    storePending({ resendAt: Date.now() - 1000 });
    mockFetch(() =>
      json(429, {
        status: 429,
        detail: 'Too many codes requested. Please try again later.',
        retryAfterSeconds: 1800,
      }),
    );
    const { user } = renderApp('/register/verify');

    await user.click(screen.getByRole('button', { name: 'Resend code' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Too many codes requested.');
    expect(screen.getByRole('button', { name: /Resend code in (30:0\d|29:59)/ })).toBeDisabled();
  });

  it('labels the code boxes as one group for screen readers', () => {
    storePending();
    renderApp('/register/verify');
    const group = screen.getByRole('group', { name: 'Verification code' });
    expect(within(group).getAllByRole('textbox')).toHaveLength(6);
    expect(digitBoxes()[0]).toHaveAttribute('autocomplete', 'one-time-code');
  });
});
