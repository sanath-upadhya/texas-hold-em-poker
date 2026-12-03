import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { json, mockFetch, pendingResponse, renderApp } from '../../test/helpers';

async function fillForm(
  user: ReturnType<typeof renderApp>['user'],
  values = { username: 'alice', email: 'alice@example.com', password: 'correct-horse' },
) {
  await user.type(screen.getByLabelText('Username'), values.username);
  await user.type(screen.getByLabelText('Email'), values.email);
  await user.type(screen.getByLabelText('Password'), values.password);
  await user.click(screen.getByRole('button', { name: 'Create account' }));
}

describe('RegisterPage', () => {
  it('emails a code and moves to the verify page (no account yet)', async () => {
    const fetch = mockFetch(() => json(202, pendingResponse()));
    const { user, router, services } = renderApp('/register');

    await fillForm(user);

    expect(await screen.findByRole('heading', { name: 'Check your email' })).toBeInTheDocument();
    expect(screen.getByText('a•••@example.com')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/register/verify');
    expect(services.auth.getState().token).toBeNull();
    expect(fetch).toHaveBeenCalledOnce();
  });

  it('shows the wait time when codes are being requested too often', async () => {
    mockFetch(() =>
      json(429, {
        status: 429,
        detail: 'Please wait before requesting another code.',
        retryAfterSeconds: 30,
      }),
    );
    const { user } = renderApp('/register');
    await fillForm(user);
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Please wait before requesting another code.',
    );
  });

  it('validates fields before calling the server', async () => {
    const fetch = mockFetch(() => json(500, {}));
    const { user } = renderApp('/register');

    await fillForm(user, { username: 'a!', email: 'nope', password: 'short' });

    expect(screen.getByLabelText('Username')).toHaveAccessibleDescription(
      'Must be 3–32 characters',
    );
    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription(
      'Enter a valid email address',
    );
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription(
      'Must be at least 8 characters',
    );
    expect(fetch).not.toHaveBeenCalled();
  });

  it('shows a taken username on the username field', async () => {
    mockFetch(() =>
      json(409, { status: 409, detail: 'Username is already taken', field: 'username' }),
    );
    const { user, router } = renderApp('/register');

    await fillForm(user);

    expect(await screen.findByText('Username is already taken')).toBeInTheDocument();
    expect(screen.getByLabelText('Username')).toHaveAttribute('aria-invalid', 'true');
    expect(router.state.location.pathname).toBe('/register');
  });

  it('shows server validation errors per field', async () => {
    mockFetch(() =>
      json(400, {
        status: 400,
        detail: 'Validation failed',
        errors: { email: 'must be a well-formed email address' },
      }),
    );
    const { user } = renderApp('/register');

    await fillForm(user);

    expect(await screen.findByText('must be a well-formed email address')).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true');
  });

  it('clears a field error when the user edits that field', async () => {
    mockFetch(() => json(500, {}));
    const { user } = renderApp('/register');
    await fillForm(user, { username: 'a!', email: 'alice@example.com', password: 'correct-horse' });

    await user.type(screen.getByLabelText('Username'), 'x');

    expect(screen.getByLabelText('Username')).not.toHaveAttribute('aria-invalid');
  });
});
