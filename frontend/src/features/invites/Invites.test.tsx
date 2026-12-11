import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { pendingPersonalInvite, savePendingPersonalInvite } from '../../core/invites/invites';
import { savePendingInvite } from '../../core/privateTables/invite';
import {
  alice,
  json,
  mockFetch,
  pendingResponse,
  invitesResponse,
  personalInvites,
  renderApp,
  validSession,
  withLobby,
} from '../../test/helpers';

const bob = { username: 'bob', avatar: 'OWL', tableName: null };

function bodyOf(fetch: ReturnType<typeof mockFetch>, url: string) {
  const call = fetch.mock.calls.find(([u]) => String(u) === url);
  return JSON.parse(String(call?.[1]?.body));
}

async function fillForm(user: ReturnType<typeof renderApp>['user']) {
  await user.type(screen.getByLabelText('Username'), 'carol');
  await user.type(screen.getByLabelText('Email'), 'carol@example.com');
  await user.type(screen.getByLabelText('Password'), 'correct-horse');
  await user.click(screen.getByRole('checkbox'));
}

describe('invite links', () => {
  it('takes a signed-out visitor to sign-up and sends the code with their details', async () => {
    const fetch = mockFetch((url) => {
      if (url === '/api/invite-codes/K7QM42AB') return json(200, bob);
      if (url === '/api/auth/register') return json(202, pendingResponse());
      return json(404, {});
    });
    const { user, router } = renderApp('/invite/k7qm-42ab');

    expect(await screen.findByText(/invited you to Hold'em/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/register');
    expect(screen.queryByText('Have an invite code?')).not.toBeInTheDocument();

    await fillForm(user);
    await user.click(screen.getByRole('button', { name: 'Create account' }));
    await screen.findByRole('heading', { name: 'Check your email' });
    expect(bodyOf(fetch, '/api/auth/register')).toMatchObject({ inviteCode: 'K7QM42AB' });
    // Sent with the details, so the browser forgets it.
    expect(pendingPersonalInvite()).toBeNull();
  });

  it('forgets a link that stopped working', async () => {
    savePendingPersonalInvite('OLDCODE2');
    mockFetch(() => json(404, { status: 404, detail: "This invite doesn't work anymore" }));
    renderApp('/register');

    expect(await screen.findByText('Have an invite code?')).toBeInTheDocument();
    await expect.poll(() => pendingPersonalInvite()).toBeNull();
    expect(screen.queryByText(/invited you/)).not.toBeInTheDocument();
  });

  it('remembers a link for a week, not longer', () => {
    const now = Date.UTC(2026, 11, 11);
    savePendingPersonalInvite('K7QM42AB', now);
    expect(pendingPersonalInvite(now + 6 * 86_400_000)).toBe('K7QM42AB');
    expect(pendingPersonalInvite(now + 8 * 86_400_000)).toBeNull();
  });

  it('takes a typed code and shows when it is wrong', async () => {
    const fetch = mockFetch((url) =>
      url === '/api/auth/register'
        ? json(400, {
            status: 400,
            detail: 'Invalid request',
            errors: { inviteCode: 'No invite with that code. Check it, or leave it empty.' },
          })
        : json(404, {}),
    );
    const { user } = renderApp('/register');

    await fillForm(user);
    await user.click(screen.getByRole('button', { name: 'Have an invite code?' }));
    await user.type(screen.getByLabelText('Invite code (optional)'), 'abcd 2345');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(
      await screen.findByText('No invite with that code. Check it, or leave it empty.'),
    ).toBeInTheDocument();
    expect(bodyOf(fetch, '/api/auth/register')).toMatchObject({ inviteCode: 'ABCD2345' });
  });

  it("names the host of a private table's link on sign-up and sends its code", async () => {
    savePendingInvite('K7QM42');
    const fetch = mockFetch((url) => {
      if (url === '/api/invite-codes/K7QM42')
        return json(200, { ...bob, tableName: "Bob's kitchen table" });
      if (url === '/api/auth/register') return json(202, pendingResponse());
      return json(404, {});
    });
    const { user } = renderApp('/register');

    expect(await screen.findByText("Bob's kitchen table")).toBeInTheDocument();
    await fillForm(user);
    await user.click(screen.getByRole('button', { name: 'Create account' }));
    await screen.findByRole('heading', { name: 'Check your email' });
    expect(bodyOf(fetch, '/api/auth/register')).toMatchObject({ tableInviteCode: 'K7QM42' });
  });

  it('offers a signed-in player Add as a friend', async () => {
    mockFetch((url, init) => {
      if (url === '/api/users/me') return json(200, alice);
      if (url === '/api/invite-codes/K7QM42AB') return json(200, bob);
      if (url === '/api/friends/requests' && init.method === 'POST')
        return json(200, { pollSeconds: 30, friends: [], received: [], sent: [] });
      return json(404, {});
    });
    const { user } = renderApp('/invite/K7QM42AB', validSession());

    await user.click(await screen.findByRole('button', { name: 'Add bob as a friend' }));
    expect(await screen.findByText('Friend request sent to bob.')).toBeInTheDocument();
  });

  it('tells you when the link is your own', async () => {
    mockFetch((url) => {
      if (url === '/api/users/me') return json(200, alice);
      if (url === '/api/invite-codes/K7QM42AB') return json(200, { ...bob, username: 'alice' });
      return json(404, {});
    });
    renderApp('/invite/K7QM42AB', validSession());

    expect(
      await screen.findByRole('heading', { name: 'This is your invite link' }),
    ).toBeInTheDocument();
  });

  it('shows your link, code and who joined on the profile, and makes a new link', async () => {
    const fetch = mockFetch(
      withLobby((url, init) => {
        if (url === '/api/users/me') return json(200, alice);
        if (url === '/api/friends')
          return json(200, { pollSeconds: 30, friends: [], received: [], sent: [] });
        if (url === '/api/invites/code' && init.method === 'POST')
          return json(200, invitesResponse({ code: 'NEWCODE2' }));
        return json(404, {});
      }),
    );
    const joined = (o: Record<string, unknown>) => ({
      fromTable: false,
      bonus: 'WAITING',
      reason: null,
      handsPlayed: 0,
      bonusChips: null,
      ...o,
    });
    personalInvites.response = invitesResponse({
      paidThisMonth: 1,
      earnedChips: 2000,
      joined: [
        joined({
          username: 'bob',
          avatar: 'OWL',
          joinedAt: '2026-12-10T12:00:00Z',
          handsPlayed: 3,
        }),
        joined({
          username: 'erin',
          avatar: 'CAT',
          joinedAt: '2026-12-05T12:00:00Z',
          bonus: 'PAID',
          bonusChips: 2000,
        }),
        joined({ username: null, avatar: null, joinedAt: '2026-12-01T12:00:00Z', fromTable: true }),
      ],
    });
    const { user } = renderApp('/profile', validSession());

    expect(await screen.findByLabelText('Your invite link')).toHaveValue(
      `${window.location.origin}/invite/K7QM42AB`,
    );
    expect(screen.getByText('K7QM42AB')).toBeInTheDocument();
    expect(screen.getByText('bob')).toBeInTheDocument();
    expect(screen.getByText('Deleted player')).toBeInTheDocument();
    expect(screen.getByText(/from your private table/)).toBeInTheDocument();
    expect(screen.getByText('3 of 5 hands')).toBeInTheDocument();
    expect(screen.getByText('+2,000 chips')).toBeInTheDocument();
    expect(screen.getByText('1 of 10')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'New link' }));
    await user.click(screen.getByRole('button', { name: 'Make a new link' }));
    expect(await screen.findByText('NEWCODE2')).toBeInTheDocument();
    expect(
      fetch.mock.calls.some(([u, i]) => u === '/api/invites/code' && i?.method === 'POST'),
    ).toBe(true);
  });

  it('says on the profile when your link is paused', async () => {
    mockFetch(
      withLobby((url) => {
        if (url === '/api/users/me') return json(200, alice);
        if (url === '/api/friends')
          return json(200, { pollSeconds: 30, friends: [], received: [], sent: [] });
        return json(404, {});
      }),
    );
    personalInvites.response = invitesResponse({ paused: true });
    renderApp('/profile', validSession());

    expect(await screen.findByText(/Your invite link is paused for now/)).toBeInTheDocument();
  });

  it('tells the inviter in the lobby who joined and which bonuses were paid, until dismissed', async () => {
    const fetch = mockFetch(
      withLobby((url, init) => {
        if (url === '/api/users/me') return json(200, alice);
        if (url === '/api/friends')
          return json(200, { pollSeconds: 30, friends: [], received: [], sent: [] });
        if (url === '/api/invites/notices/dismiss' && init.method === 'POST')
          return new Response(null, { status: 204 });
        return json(404, {});
      }),
    );
    personalInvites.notices = [
      { kind: 'PAID', username: 'bob', avatar: 'OWL', at: '2026-12-11T10:00:00Z', chips: 2000 },
      { kind: 'JOINED', username: 'carol', avatar: 'CAT', at: '2026-12-11T09:00:00Z', chips: null },
    ];
    const { user } = renderApp('/lobby', validSession());

    const news = await screen.findByRole('region', { name: 'Invite news' });
    expect(news).toHaveTextContent('+2,000 chips. bob played their first 5 hands.');
    expect(news).toHaveTextContent(
      "carol joined from your invite. You're friends now. You'll get 2,000 chips once they've played 5 hands.",
    );
    await user.click(screen.getByRole('button', { name: 'Dismiss' }));
    await expect.poll(() => screen.queryByRole('region', { name: 'Invite news' })).toBeNull();
    expect(
      fetch.mock.calls.some(
        ([u, i]) => u === '/api/invites/notices/dismiss' && i?.method === 'POST',
      ),
    ).toBe(true);
  });
});
