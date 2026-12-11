import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type {
  AdminInvitesResponse,
  AdminPlayerInvitesResponse,
  AdminUserResponse,
} from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

const admin: typeof alice = { ...alice, role: 'ADMIN' };

const overview = (over: Partial<AdminInvitesResponse> = {}): AdminInvitesResponse => ({
  held: [
    {
      id: '6b1f8a52-0c3e-4d7a-9f5e-2a1b3c4d5e6f',
      inviter: 'bob',
      player: 'bob_two',
      joinedAt: '2026-12-09T18:00:00Z',
      reason: 'SAME_IP',
      hands: 2,
      table: false,
      self: false,
    },
  ],
  topInviters: [{ username: 'bob', signUps: 4, paid: 2, chips: 4_000 }],
  pausedCodes: [{ username: 'carol', pausedAt: '2026-12-10T08:00:00Z', signUps: 20 }],
  bonusChips: 2_000,
  handsNeeded: 5,
  monthlyCap: 10,
  codePauseSignUps: 20,
  ...over,
});

const carolInvites = (
  over: Partial<AdminPlayerInvitesResponse> = {},
): AdminPlayerInvitesResponse => ({
  code: 'K7QM42AB',
  pausedAt: '2026-12-10T08:00:00Z',
  invitedBy: {
    username: 'bob',
    table: false,
    joinedAt: '2026-11-20T10:00:00Z',
    state: 'PAID',
    reason: null,
  },
  invites: [
    {
      id: 'a1',
      username: 'dan',
      joinedAt: '2026-12-10T07:00:00Z',
      table: false,
      state: 'WAITING',
      reason: null,
      hands: 3,
      bonusChips: null,
      decidedBy: null,
    },
    {
      id: 'a2',
      username: 'erin',
      joinedAt: '2026-12-01T07:00:00Z',
      table: true,
      state: 'NOT_PAID',
      reason: 'DENIED',
      hands: 5,
      bonusChips: null,
      decidedBy: 'sanath',
    },
  ],
  paidThisMonth: 1,
  monthlyCap: 10,
  earnedChips: 2_000,
  handsNeeded: 5,
  ...over,
});

const carolPage: AdminUserResponse = {
  username: 'carol',
  email: 'carol@example.com',
  avatar: 'OWL',
  role: 'PLAYER',
  status: 'ACTIVE',
  lockedAt: null,
  self: false,
  createdAt: '2026-11-03T10:00:00Z',
  lastSeenAt: '2026-12-05T19:00:00Z',
  balance: 52_000,
  atTables: 0,
  seats: [],
  handsPlayed: 10,
  netWon: 0,
  chipHistory: [],
  actions: [],
};

function adminFetch(
  handler: (url: string, init: RequestInit) => Response | undefined = () => undefined,
) {
  return mockFetch(
    withLobby((url, init) => {
      const answer = handler(url, init);
      if (answer) return answer;
      if (url === '/api/admin/invites') return json(200, overview());
      if (url.startsWith('/api/admin/users?'))
        return json(200, { users: [], page: 0, pageSize: 25, total: 0 });
      if (url === '/api/admin/users/carol') return json(200, carolPage);
      if (url === '/api/admin/users/carol/invites') return json(200, carolInvites());
      if (url.startsWith('/api/admin/actions')) return json(200, { actions: [], nextBefore: null });
      return json(200, admin);
    }),
  );
}

const posts = (fetch: ReturnType<typeof mockFetch>) =>
  fetch.mock.calls
    .filter(([, init]) => init?.method === 'POST')
    .map(([url, init]) => ({
      url: String(url),
      body: init?.body ? JSON.parse(String(init.body)) : undefined,
    }));

describe('Admin › Invites', () => {
  beforeEach(() => localStorage.clear());

  it('lists held bonuses, top inviters and paused codes', async () => {
    adminFetch();
    const { user, router } = renderApp('/admin', validSession());

    await user.click(await screen.findByRole('tab', { name: 'Invites' }));
    const held = await screen.findByRole('region', { name: 'Held bonuses (1)' });
    expect(router.state.location.search).toBe('?tab=invites');
    expect(
      within(held).getByText(/the address the inviter last logged in from/),
    ).toBeInTheDocument();
    expect(within(held).getByText(/2 of 5 hands played/)).toBeInTheDocument();
    const top = screen.getByRole('region', { name: 'Top inviters this month' });
    expect(within(top).getByRole('link', { name: 'bob' })).toHaveAttribute(
      'href',
      '/admin/users/bob',
    );
    expect(within(top).getByText('4,000')).toBeInTheDocument();
    const paused = screen.getByRole('region', { name: 'Paused invite codes' });
    expect(within(paused).getByText(/after 20 sign-ups/)).toBeInTheDocument();
    expect(within(paused).getByRole('link', { name: 'Review' })).toHaveAttribute(
      'href',
      '/admin/users/carol#invites',
    );
  });

  it('allows a held bonus and says what happened', async () => {
    const fetch = adminFetch((url) =>
      url.endsWith('/allow')
        ? json(200, { state: 'WAITING', invites: overview({ held: [] }) })
        : undefined,
    );
    const { user } = renderApp('/admin?tab=invites', validSession());

    await user.click(await screen.findByRole('button', { name: 'Allow' }));
    expect(screen.getByText(/once bob_two has played 5 hands/)).toBeInTheDocument();
    await user.type(screen.getByLabelText('Reason (optional)'), 'Flatmates');
    await user.click(screen.getByRole('button', { name: 'Allow bonus' }));

    expect(
      await screen.findByText('Allowed. bob is paid once bob_two has played the hands.'),
    ).toBeInTheDocument();
    expect(screen.getByText(/Nothing held/)).toBeInTheDocument();
    expect(posts(fetch)).toEqual([
      {
        url: '/api/admin/invites/6b1f8a52-0c3e-4d7a-9f5e-2a1b3c4d5e6f/allow',
        body: { reason: 'Flatmates' },
      },
    ]);
  });

  it('needs a reason to deny', async () => {
    const fetch = adminFetch((url) =>
      url.endsWith('/deny') ? json(200, overview({ held: [] })) : undefined,
    );
    const { user } = renderApp('/admin?tab=invites', validSession());

    await user.click(await screen.findByRole('button', { name: 'Deny' }));
    await user.click(screen.getByRole('button', { name: 'Deny bonus' }));
    expect(screen.getByText('Say why, for the activity log')).toBeInTheDocument();
    expect(posts(fetch)).toEqual([]);

    await user.type(screen.getByLabelText('Reason'), 'Same person');
    await user.click(screen.getByRole('button', { name: 'Deny bonus' }));
    expect(
      await screen.findByText('Denied the bonus for bob inviting bob_two.'),
    ).toBeInTheDocument();
    expect(posts(fetch)[0].body).toEqual({ reason: 'Same person' });
  });

  it("doesn't let admins decide their own invites", async () => {
    adminFetch((url) =>
      url === '/api/admin/invites'
        ? json(200, overview({ held: [{ ...overview().held[0], self: true }] }))
        : undefined,
    );
    renderApp('/admin?tab=invites', validSession());

    expect(
      await screen.findByText('Your own invite: another admin decides it.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Allow' })).not.toBeInTheDocument();
  });

  it("shows a player's invites and unpauses their code", async () => {
    const fetch = adminFetch((url) =>
      url.endsWith('/invite-code/unpause')
        ? json(200, carolInvites({ pausedAt: null }))
        : undefined,
    );
    const { user } = renderApp('/admin/users/carol', validSession());

    const section = await screen.findByRole('region', { name: 'Invites' });
    expect(await within(section).findByText('K7QM42AB')).toBeInTheDocument();
    expect(within(section).getByText(/^Paused/)).toBeInTheDocument();
    expect(within(section).getByText(/Bonus: paid to the inviter/)).toBeInTheDocument();
    expect(within(section).getByText('Waiting: 3 of 5 hands')).toBeInTheDocument();
    expect(within(section).getByText('Not paid: denied by an admin')).toBeInTheDocument();
    expect(within(section).getByText(/decided by sanath/)).toBeInTheDocument();

    await user.click(within(section).getByRole('button', { name: 'Unpause invite code' }));
    await user.click(within(section).getByRole('button', { name: 'Unpause code' }));
    expect(
      await within(section).findByText("Unpaused carol's invite code. Their link works again."),
    ).toBeInTheDocument();
    expect(within(section).getByText('Working')).toBeInTheDocument();
    expect(posts(fetch)).toEqual([{ url: '/api/admin/users/carol/invite-code/unpause', body: {} }]);
  });

  it("resets a player's code", async () => {
    const fetch = adminFetch((url) =>
      url.endsWith('/invite-code/reset')
        ? json(200, carolInvites({ code: 'ZZQM42AB', pausedAt: null }))
        : url === '/api/admin/users/carol/invites'
          ? json(200, carolInvites({ pausedAt: null }))
          : undefined,
    );
    const { user } = renderApp('/admin/users/carol', validSession());

    const section = await screen.findByRole('region', { name: 'Invites' });
    await user.click(await within(section).findByRole('button', { name: 'Reset invite code' }));
    await user.type(within(section).getByLabelText('Reason (optional)'), 'Posted publicly');
    await user.click(within(section).getByRole('button', { name: 'Reset code' }));

    expect(await within(section).findByText('ZZQM42AB')).toBeInTheDocument();
    expect(posts(fetch)).toEqual([
      { url: '/api/admin/users/carol/invite-code/reset', body: { reason: 'Posted publicly' } },
    ]);
  });
});
