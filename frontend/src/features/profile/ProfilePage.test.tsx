import { act, screen, within } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

describe('ProfilePage', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('shows the user details with their current avatar selected', async () => {
    mockFetch(withLobby(() => json(200, { ...alice, chipBalance: 48_200 })));
    renderApp('/profile', validSession());

    const details = await screen.findByRole('region', { name: 'Your details' });
    expect(within(details).getByRole('heading', { name: 'alice' })).toBeInTheDocument();
    expect(within(details).getByText('alice@example.com')).toBeInTheDocument();
    expect(within(details).getByText('48,200')).toBeInTheDocument();
    expect(within(details).getByText('Member since November 2, 2026')).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Fox' })).toBeChecked();
    expect(screen.getByRole('group', { name: 'Poker' })).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Animals' })).toBeInTheDocument();
    expect(screen.getAllByRole('radio')).toHaveLength(16);
    expect(screen.getByRole('button', { name: 'Save profile' })).toBeDisabled();
  });

  it('saves a new avatar, then goes back to the lobby after 3 seconds', async () => {
    // Time still flows (for user events); the redirect delay is skipped with advanceTimersByTime.
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const fetch = mockFetch(
      withLobby((_url, init) =>
        init.method === 'PUT' ? json(200, { ...alice, avatar: 'OWL' }) : json(200, alice),
      ),
    );
    const { user, services, router } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Owl' }));
    await user.click(screen.getByRole('button', { name: 'Save profile' }));

    expect(await screen.findByText(/Profile saved/)).toBeInTheDocument();
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT');
    expect(put?.[0]).toBe('/api/users/me/avatar');
    expect(JSON.parse(String(put?.[1]?.body))).toEqual({ avatar: 'OWL' });
    expect(screen.getByRole('radio', { name: 'Owl' })).toBeChecked();
    expect(screen.getByRole('button', { name: 'Save profile' })).toBeDisabled();
    // The header and other pages read the same cached user.
    expect(services.queryClient.getQueryData(['me'])).toMatchObject({ avatar: 'OWL' });

    act(() => vi.advanceTimersByTime(2900));
    expect(router.state.location.pathname).toBe('/profile');
    act(() => vi.advanceTimersByTime(200));
    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
  });

  it('picking another avatar after saving cancels the redirect', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    mockFetch(
      withLobby((_url, init) =>
        init.method === 'PUT' ? json(200, { ...alice, avatar: 'OWL' }) : json(200, alice),
      ),
    );
    const { user, router } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Owl' }));
    await user.click(screen.getByRole('button', { name: 'Save profile' }));
    await screen.findByText(/Profile saved/);
    await user.click(screen.getByRole('radio', { name: 'Bear' }));

    act(() => vi.advanceTimersByTime(5000));
    expect(router.state.location.pathname).toBe('/profile');
    expect(screen.queryByText(/Profile saved/)).not.toBeInTheDocument();
  });

  it('cancel goes back to the lobby without saving', async () => {
    const fetch = mockFetch(withLobby(() => json(200, alice)));
    const { user, router } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Shark' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/lobby');
    expect(fetch.mock.calls.some(([, init]) => init?.method === 'PUT')).toBe(false);
  });

  it('shows an error when saving fails and keeps the choice', async () => {
    mockFetch(
      withLobby((_url, init) =>
        init.method === 'PUT'
          ? json(400, {
              status: 400,
              detail: 'Validation failed',
              errors: { avatar: 'Unknown avatar' },
            })
          : json(200, alice),
      ),
    );
    const { user } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Crown' }));
    await user.click(screen.getByRole('button', { name: 'Save profile' }));

    expect(await screen.findByRole('alert')).toHaveTextContent("Couldn't save your avatar.");
    expect(screen.getByRole('radio', { name: 'Crown' })).toBeChecked();
  });

  it('is reached from the header', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { user, router } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('link', { name: 'Your profile' }));

    expect(await screen.findByRole('heading', { name: 'Profile' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/profile');
  });
  describe('change password', () => {
    async function fillPasswords(
      user: ReturnType<typeof renderApp>['user'],
      current: string,
      next: string,
      confirm = next,
    ) {
      await user.click(await screen.findByRole('button', { name: 'Change password' }));
      await user.type(screen.getByLabelText('Current password'), current);
      await user.type(screen.getByLabelText('New password'), next);
      await user.type(screen.getByLabelText('Confirm new password'), confirm);
      await user.click(screen.getByRole('button', { name: 'Update password' }));
    }

    it('shows the password boxes only after clicking Change password', async () => {
      mockFetch(withLobby(() => json(200, alice)));
      const { user } = renderApp('/profile', validSession());

      const open = await screen.findByRole('button', { name: 'Change password' });
      expect(screen.queryByLabelText('Current password')).not.toBeInTheDocument();
      await user.click(open);
      expect(screen.getByLabelText('Current password')).toHaveFocus();
      expect(screen.getByLabelText('New password')).toBeInTheDocument();
      expect(screen.getByLabelText('Confirm new password')).toBeInTheDocument();

      await user.click(
        within(screen.getByRole('form', { name: 'Change password' })).getByRole('button', {
          name: 'Cancel',
        }),
      );
      expect(screen.queryByLabelText('Current password')).not.toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Change password' })).toBeInTheDocument();
    });

    it('sends the current and new password, then closes the boxes', async () => {
      const fetch = mockFetch(
        withLobby((url) =>
          url === '/api/users/me/password' ? new Response(null, { status: 204 }) : json(200, alice),
        ),
      );
      const { user, router } = renderApp('/profile', validSession());

      await fillPasswords(user, 'correct-horse', 'battery-staple');

      expect(await screen.findByText('Password changed.')).toBeInTheDocument();
      const put = fetch.mock.calls.find(([url]) => url === '/api/users/me/password');
      expect(put?.[1]?.method).toBe('PUT');
      expect(JSON.parse(String(put?.[1]?.body))).toEqual({
        currentPassword: 'correct-horse',
        newPassword: 'battery-staple',
      });
      expect(screen.queryByLabelText('Current password')).not.toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Change password' })).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/profile');
    });

    it('checks the new password before sending', async () => {
      const fetch = mockFetch(withLobby(() => json(200, alice)));
      const { user } = renderApp('/profile', validSession());

      await fillPasswords(user, 'correct-horse', 'battery-staple', 'battery-stapler');

      expect(screen.getByLabelText('Confirm new password')).toHaveAccessibleDescription(
        "Passwords don't match",
      );
      expect(fetch.mock.calls.some(([url]) => url === '/api/users/me/password')).toBe(false);
    });

    it('shows a wrong current password on its field and stays signed in', async () => {
      mockFetch(
        withLobby((url) =>
          url === '/api/users/me/password'
            ? json(400, {
                status: 400,
                detail: 'Validation failed',
                errors: { currentPassword: 'Current password is incorrect' },
              })
            : json(200, alice),
        ),
      );
      const { user, router } = renderApp('/profile', validSession());

      await fillPasswords(user, 'wrong-password', 'battery-staple');

      expect(await screen.findByLabelText('Current password')).toHaveAccessibleDescription(
        'Current password is incorrect',
      );
      expect(screen.queryByText('Password changed.')).not.toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/profile');
    });
  });
  describe('delete account', () => {
    async function openDelete(user: ReturnType<typeof renderApp>['user']) {
      const zone = await screen.findByRole('region', { name: 'Delete account' });
      await user.click(within(zone).getByRole('button', { name: 'Delete account' }));
      return zone;
    }

    it('lists what happens with the current chip balance and needs the password', async () => {
      mockFetch(withLobby(() => json(200, { ...alice, chipBalance: 37_450 })));
      const { user } = renderApp('/profile', validSession());

      const zone = await openDelete(user);

      expect(within(zone).getByText('37,450')).toBeInTheDocument();
      expect(within(zone).getByLabelText('Enter your password to confirm')).toHaveFocus();
      expect(within(zone).getByRole('button', { name: 'Delete my account' })).toBeDisabled();

      await user.click(within(zone).getByRole('button', { name: 'Keep my account' }));
      expect(
        within(zone).queryByLabelText('Enter your password to confirm'),
      ).not.toBeInTheDocument();
    });

    it('deletes, signs out and shows a notice on the sign-in page', async () => {
      const fetch = mockFetch(
        withLobby((url) =>
          url === '/api/users/me/delete' ? new Response(null, { status: 204 }) : json(200, alice),
        ),
      );
      const { user, router, services } = renderApp('/profile', validSession());

      const zone = await openDelete(user);
      await user.type(
        within(zone).getByLabelText('Enter your password to confirm'),
        'correct-horse',
      );
      await user.click(within(zone).getByRole('button', { name: 'Delete my account' }));

      expect(await screen.findByText('Your account has been deleted.')).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/login');
      expect(services.auth.getState().token).toBeNull();
      const call = fetch.mock.calls.find(([url]) => url === '/api/users/me/delete');
      expect(call?.[1]?.method).toBe('POST');
      expect(JSON.parse(String(call?.[1]?.body))).toEqual({ password: 'correct-horse' });
    });

    it('shows a wrong password on the field and keeps the account', async () => {
      mockFetch(
        withLobby((url) =>
          url === '/api/users/me/delete'
            ? json(400, {
                status: 400,
                detail: 'Validation failed',
                errors: { password: 'Password is incorrect' },
              })
            : json(200, alice),
        ),
      );
      const { user, router, services } = renderApp('/profile', validSession());

      const zone = await openDelete(user);
      await user.type(within(zone).getByLabelText('Enter your password to confirm'), 'wrong-one');
      await user.click(within(zone).getByRole('button', { name: 'Delete my account' }));

      expect(await within(zone).findByText('Password is incorrect')).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/profile');
      expect(services.auth.getState().token).not.toBeNull();
    });

    it('asks to leave the table first while seated', async () => {
      mockFetch(
        withLobby((url) =>
          url === '/api/users/me/delete'
            ? json(409, {
                status: 409,
                detail: 'Leave your table first, then delete your account.',
                field: 'seat',
              })
            : json(200, alice),
        ),
      );
      const { user } = renderApp('/profile', validSession());

      const zone = await openDelete(user);
      await user.type(
        within(zone).getByLabelText('Enter your password to confirm'),
        'correct-horse',
      );
      await user.click(within(zone).getByRole('button', { name: 'Delete my account' }));

      expect(await within(zone).findByRole('alert')).toHaveTextContent(
        'Leave your table first, then delete your account.',
      );
    });
  });
});
