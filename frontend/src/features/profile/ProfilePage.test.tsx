import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';

describe('ProfilePage', () => {
  it('shows the user details with their current avatar selected', async () => {
    mockFetch(() => json(200, { ...alice, chipBalance: 48_200 }));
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
    expect(screen.getByRole('button', { name: 'Save avatar' })).toBeDisabled();
  });

  it('saves a new avatar', async () => {
    const fetch = mockFetch((_url, init) =>
      init.method === 'PUT' ? json(200, { ...alice, avatar: 'OWL' }) : json(200, alice),
    );
    const { user, services } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Owl' }));
    await user.click(screen.getByRole('button', { name: 'Save avatar' }));

    expect(await screen.findByText('Avatar saved.')).toBeInTheDocument();
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT');
    expect(put?.[0]).toBe('/api/users/me/avatar');
    expect(JSON.parse(String(put?.[1]?.body))).toEqual({ avatar: 'OWL' });
    expect(screen.getByRole('radio', { name: 'Owl' })).toBeChecked();
    expect(screen.getByRole('button', { name: 'Save avatar' })).toBeDisabled();
    // The header and other pages read the same cached user.
    expect(services.queryClient.getQueryData(['me'])).toMatchObject({ avatar: 'OWL' });
  });

  it('cancel goes back to the saved avatar', async () => {
    mockFetch(() => json(200, alice));
    const { user } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Shark' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(screen.getByRole('radio', { name: 'Fox' })).toBeChecked();
    expect(screen.queryByRole('button', { name: 'Cancel' })).not.toBeInTheDocument();
  });

  it('shows an error when saving fails and keeps the choice', async () => {
    mockFetch((_url, init) =>
      init.method === 'PUT'
        ? json(400, {
            status: 400,
            detail: 'Validation failed',
            errors: { avatar: 'Unknown avatar' },
          })
        : json(200, alice),
    );
    const { user } = renderApp('/profile', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Crown' }));
    await user.click(screen.getByRole('button', { name: 'Save avatar' }));

    expect(await screen.findByRole('alert')).toHaveTextContent("Couldn't save your avatar.");
    expect(screen.getByRole('radio', { name: 'Crown' })).toBeChecked();
  });

  it('is reached from the header', async () => {
    mockFetch(() => json(200, alice));
    const { user, router } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('link', { name: 'Your profile' }));

    expect(await screen.findByRole('heading', { name: 'Profile' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/profile');
  });
});
