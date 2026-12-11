import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type {
  AdminActionResponse,
  AdminPlayerInvitesResponse,
  AdminUserPageResponse,
  AdminUserResponse,
} from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

const admin: typeof alice = { ...alice, role: 'ADMIN' };

const bobPage = (over: Partial<AdminUserResponse> = {}): AdminUserResponse => ({
  username: 'bob',
  email: 'bob@example.com',
  avatar: 'FOX',
  role: 'PLAYER',
  status: 'ACTIVE',
  lockedAt: null,
  self: false,
  createdAt: '2026-11-03T10:00:00Z',
  lastSeenAt: '2026-12-05T19:00:00Z',
  balance: 12_840,
  atTables: 4_200,
  seats: [{ tableId: 3, tableName: 'Main Street 2', privateTable: false, stack: 4_200 }],
  handsPlayed: 1_312,
  netWon: 6_840,
  chipHistory: [
    {
      id: 9,
      type: 'BUY_IN',
      amount: -4_200,
      balanceAfter: 12_840,
      tableName: 'Main Street 2',
      note: null,
      createdAt: '2026-12-05T19:20:00Z',
    },
  ],
  actions: [],
  ...over,
});

const list: AdminUserPageResponse = {
  users: [
    {
      username: 'bob',
      email: 'b***@example.com',
      avatar: 'FOX',
      role: 'PLAYER',
      chips: 17_040,
      handsPlayed: 1_312,
      lastSeenAt: null,
      playing: true,
      status: 'ACTIVE',
    },
    {
      username: 'carol',
      email: 'c***@example.com',
      avatar: null,
      role: 'ANALYTICS',
      chips: 9_310,
      handsPlayed: 288,
      lastSeenAt: null,
      playing: false,
      status: 'LOCKED',
    },
  ],
  page: 0,
  pageSize: 25,
  total: 2,
};

const logEntry: AdminActionResponse = {
  id: 7,
  createdAt: '2026-12-05T19:42:00Z',
  admin: null,
  target: 'carol',
  action: 'ROLE_CHANGE',
  fromRole: 'PLAYER',
  toRole: 'ANALYTICS',
  amount: null,
  reason: 'Set with scripts/set-role.sh',
  detail: null,
};

const bobInvites: AdminPlayerInvitesResponse = {
  code: 'K7QM42AB',
  pausedAt: null,
  invitedBy: null,
  invites: [],
  paidThisMonth: 0,
  monthlyCap: 10,
  earnedChips: 0,
  handsNeeded: 5,
};

function adminFetch(
  handler: (url: string, init: RequestInit) => Response | undefined = () => undefined,
) {
  return mockFetch(
    withLobby((url, init) => {
      const answer = handler(url, init);
      if (answer) return answer;
      if (url.startsWith('/api/admin/users?')) return json(200, list);
      if (url === '/api/admin/users/bob') return json(200, bobPage());
      if (url === '/api/admin/users/bob/invites') return json(200, bobInvites);
      if (url.startsWith('/api/admin/actions'))
        return json(200, { actions: [logEntry], nextBefore: null });
      return json(200, admin);
    }),
  );
}

const calls = (fetch: ReturnType<typeof mockFetch>, method: string) =>
  fetch.mock.calls
    .filter(([, init]) => (init?.method ?? 'GET') === method)
    .map(([url, init]) => ({
      url: String(url),
      body: init?.body ? JSON.parse(String(init.body)) : undefined,
    }));

describe('Admin', () => {
  beforeEach(() => localStorage.clear());

  it('is a tab for admins that lists and searches players', async () => {
    const fetch = adminFetch();
    const { user, router } = renderApp('/lobby', validSession());

    await user.click(await screen.findByRole('link', { name: 'Admin' }));
    expect(router.state.location.pathname).toBe('/admin');
    expect(await screen.findByText(/^2 players/)).toBeInTheDocument();
    const table = screen.getByRole('table');
    expect(within(table).getByText('17,040')).toBeInTheDocument();
    expect(within(table).getByText('Playing now')).toBeInTheDocument();
    expect(within(table).getByText('Locked')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Search players'), 'bo');
    await user.click(screen.getByRole('button', { name: 'Staff' }));
    await screen.findByText(/match “bo”/);
    expect(router.state.location.search).toBe('?filter=staff');
    expect(
      calls(fetch, 'GET').some((c) => c.url === '/api/admin/users?q=bo&filter=staff&page=0'),
    ).toBe(true);
  });

  it('keeps players and analytics staff out', async () => {
    mockFetch(withLobby(() => json(200, { ...alice, role: 'ANALYTICS' })));
    const { router } = renderApp('/admin', validSession());

    await screen.findByRole('heading', { name: /lobby/i });
    expect(router.state.location.pathname).toBe('/lobby');
    expect(screen.queryByRole('link', { name: 'Admin' })).not.toBeInTheDocument();
  });

  it('shows the activity log, with set-role.sh as the command line', async () => {
    adminFetch();
    const { user } = renderApp('/admin', validSession());

    await user.click(await screen.findByRole('tab', { name: 'Activity log' }));

    expect(await screen.findByText('Command line')).toBeInTheDocument();
    expect(screen.getByText('Player → Analytics')).toBeInTheDocument();
    expect(screen.getByText('“Set with scripts/set-role.sh”')).toBeInTheDocument();
  });

  it("shows a player's page and adds chips with a reason", async () => {
    const fetch = adminFetch((url, init) =>
      url === '/api/admin/users/bob/chips' && init.method === 'POST'
        ? json(200, bobPage({ balance: 17_840 }))
        : undefined,
    );
    const { user } = renderApp('/admin/users/bob', validSession());

    expect(await screen.findByRole('heading', { name: /bob/ })).toBeInTheDocument();
    expect(screen.getByText('bob@example.com')).toBeInTheDocument();
    expect(screen.getByText('+6,840')).toBeInTheDocument();
    expect(screen.getByText('Bought in · Main Street 2')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Adjust chips' }));
    const form = screen.getByRole('form', { name: 'Adjust chips' });
    await user.click(within(form).getByRole('button', { name: 'Add chips' }));
    expect(within(form).getByText('Enter a whole number of chips above zero')).toBeInTheDocument();
    expect(within(form).getByText('Say why, for the activity log')).toBeInTheDocument();

    await user.type(within(form).getByLabelText('Amount'), '5000');
    expect(within(form).getByText('Balance 12,840 → 17,840')).toBeInTheDocument();
    await user.type(within(form).getByLabelText('Reason'), 'Lost chips in a restart');
    await user.click(within(form).getByRole('button', { name: 'Add 5,000 chips' }));

    expect(
      await screen.findByText(/Added 5,000 chips to bob. Their balance is now 17,840./),
    ).toBeInTheDocument();
    expect(calls(fetch, 'POST').find((c) => c.url.endsWith('/chips'))?.body).toEqual({
      amount: 5000,
      reason: 'Lost chips in a restart',
    });
  });

  it('removes chips as a negative amount, never more than the balance', async () => {
    const fetch = adminFetch((url) =>
      url === '/api/admin/users/bob/chips' ? json(200, bobPage({ balance: 12_740 })) : undefined,
    );
    const { user } = renderApp('/admin/users/bob', validSession());

    await user.click(await screen.findByRole('button', { name: 'Adjust chips' }));
    const form = screen.getByRole('form', { name: 'Adjust chips' });
    await user.click(within(form).getByRole('button', { name: 'Remove' }));
    await user.type(within(form).getByLabelText('Amount'), '20000');
    await user.type(within(form).getByLabelText('Reason'), 'x');
    await user.click(within(form).getByRole('button', { name: 'Remove 20,000 chips' }));
    expect(within(form).getByText('Their balance is only 12,840')).toBeInTheDocument();

    await user.clear(within(form).getByLabelText('Amount'));
    await user.type(within(form).getByLabelText('Amount'), '100');
    await user.click(within(form).getByRole('button', { name: 'Remove 100 chips' }));
    await screen.findByText(/Removed 100 chips from bob/);
    expect(calls(fetch, 'POST').find((c) => c.url.endsWith('/chips'))?.body.amount).toBe(-100);
  });

  it('locks an account, then offers to unlock it', async () => {
    const fetch = adminFetch((url) =>
      url === '/api/admin/users/bob/lock'
        ? json(200, bobPage({ status: 'LOCKED', lockedAt: '2026-12-05T20:00:00Z' }))
        : undefined,
    );
    const { user } = renderApp('/admin/users/bob', validSession());

    await user.click(await screen.findByRole('button', { name: 'Lock account' }));
    const form = screen.getByRole('form', { name: 'Lock bob?' });
    expect(within(form).getByText(/sat out at Main Street 2/)).toBeInTheDocument();
    await user.type(within(form).getByLabelText('Reason'), 'Chip dumping');
    await user.click(within(form).getByRole('button', { name: 'Lock account' }));

    expect(await screen.findByText("Locked bob's account.")).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unlock account' })).toBeInTheDocument();
    expect(screen.getByText(/They can't sign in until an admin unlocks/)).toBeInTheDocument();
    expect(calls(fetch, 'POST').find((c) => c.url.endsWith('/lock'))?.body).toEqual({
      reason: 'Chip dumping',
    });
  });

  it('deletes only after the username is typed, then goes back to the list', async () => {
    const fetch = adminFetch((url) =>
      url === '/api/admin/users/bob/delete' ? new Response(null, { status: 204 }) : undefined,
    );
    const { user, router } = renderApp('/admin/users/bob', validSession());

    await user.click(await screen.findByRole('button', { name: 'Delete account' }));
    const form = screen.getByRole('form', { name: 'Delete bob?' });
    expect(within(form).getByText(/their 17,040 chips are gone/)).toBeInTheDocument();
    await user.type(within(form).getByLabelText('Reason'), 'Asked by email');
    await user.type(within(form).getByLabelText('Type bob to confirm'), 'bobby');
    await user.click(within(form).getByRole('button', { name: 'Delete account' }));
    expect(within(form).getByText('Type bob to confirm', { selector: 'span' })).toBeInTheDocument();
    expect(calls(fetch, 'POST').some((c) => c.url.endsWith('/delete'))).toBe(false);

    await user.clear(within(form).getByLabelText('Type bob to confirm'));
    await user.type(within(form).getByLabelText('Type bob to confirm'), 'bob');
    await user.click(within(form).getByRole('button', { name: 'Delete account' }));

    expect(await screen.findByText("Deleted bob's account.")).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/admin');
  });

  it('offers no actions on your own account', async () => {
    adminFetch((url) =>
      url === '/api/admin/users/bob' ? json(200, bobPage({ self: true })) : undefined,
    );
    renderApp('/admin/users/bob', validSession());

    expect(await screen.findByText(/This is your own account/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Lock account' })).not.toBeInTheDocument();
  });

  it('changes a role', async () => {
    const fetch = adminFetch((url, init) =>
      url === '/api/admin/users/bob/role' && init.method === 'PUT'
        ? json(200, { username: 'bob', role: 'ADMIN', previousRole: 'PLAYER' })
        : undefined,
    );
    const { user } = renderApp('/admin/users/bob', validSession());

    await user.click(await screen.findByRole('button', { name: 'Change role' }));
    const form = screen.getByRole('form', { name: 'Change role' });
    expect(within(form).getByRole('button', { name: 'Save role' })).toBeDisabled();
    await user.click(within(form).getByRole('button', { name: 'Admin' }));
    await user.click(within(form).getByRole('button', { name: 'Save role' }));

    expect(await screen.findByText('bob is now Admin.')).toBeInTheDocument();
    expect(calls(fetch, 'PUT')[0].body).toEqual({ role: 'ADMIN' });
  });

  it('sends admins to Admin from the profile', async () => {
    adminFetch();
    renderApp('/profile', validSession());

    expect(await screen.findByRole('link', { name: 'Open Admin' })).toHaveAttribute(
      'href',
      '/admin',
    );
  });
});
