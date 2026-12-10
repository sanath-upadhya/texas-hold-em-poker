import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { DeployOverviewResponse, DeployResponse } from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

const admin: typeof alice = { ...alice, role: 'ADMIN' };
const STEPS = [
  'Pull the new images',
  'Back up the database',
  'Update OpenBao, Postgres, Valkey and logs',
  'Replace backend 1',
  'Replace backend 2',
  'Replace the website',
  'Reload HTTPS',
];
const minutesAgo = (m: number) => new Date(Date.now() - m * 60_000).toISOString();

const deploy = (over: Partial<DeployResponse> = {}): DeployResponse => ({
  id: 1,
  version: 'sha-f8ef712',
  status: 'SUCCEEDED',
  requestedBy: null,
  note: null,
  requestedAt: minutesAgo(120),
  startedAt: minutesAgo(120),
  finishedAt: minutesAgo(115),
  step: 7,
  error: null,
  ...over,
});

const overview = (over: Partial<DeployOverviewResponse> = {}): DeployOverviewResponse => ({
  helper: { lastSeenAt: minutesAgo(0), online: true },
  live: {
    version: 'sha-f8ef712',
    title: 'Serve the app over HTTPS',
    pr: 89,
    deployedAt: minutesAgo(115),
  },
  newest: {
    version: 'sha-a91c3e0',
    title: 'Deploy latest button',
    pr: 92,
    mergedAt: minutesAgo(14),
    changes: [
      { pr: 92, title: 'Deploy latest button', migration: true },
      { pr: 91, title: 'Run the deployed commit’s own deploy script', migration: false },
    ],
  },
  upToDate: false,
  current: null,
  recent: [deploy()],
  steps: STEPS,
  ...over,
});

function deployFetch(base: () => DeployOverviewResponse = () => overview()) {
  return mockFetch(
    withLobby((url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/admin/deploy' && method === 'GET') return json(200, base());
      if (url === '/api/admin/deploy' && method === 'POST') {
        const body = JSON.parse(String(init?.body)) as { note?: string };
        return json(
          200,
          overview({
            current: deploy({
              id: 2,
              version: 'sha-a91c3e0',
              status: 'REQUESTED',
              requestedBy: 'alice',
              note: body.note ?? null,
              requestedAt: minutesAgo(0),
              startedAt: null,
              finishedAt: null,
              step: null,
            }),
          }),
        );
      }
      if (url === '/api/admin/deploy/cancel') return json(200, overview());
      if (url.startsWith('/api/admin/users?'))
        return json(200, { users: [], page: 0, pageSize: 25, total: 0 });
      if (url.startsWith('/api/admin/actions')) return json(200, { actions: [], nextBefore: null });
      return json(200, admin);
    }),
  );
}

describe('Admin Deploy tab', () => {
  beforeEach(() => localStorage.clear());

  it('shows what is live, the newest release and its changes', async () => {
    deployFetch();
    const { user } = renderApp('/admin', validSession());
    await user.click(await screen.findByRole('tab', { name: 'Deploy' }));

    expect(await screen.findByText('2 changes since the live version')).toBeInTheDocument();
    expect(screen.getAllByText('sha-f8ef712').length).toBeGreaterThan(0);
    expect(screen.getByText('sha-a91c3e0')).toBeInTheDocument();
    expect(screen.getByText('Database change')).toBeInTheDocument();
    expect(screen.getByText(/Command line/)).toBeInTheDocument();
  });

  it('asks before deploying and sends the note', async () => {
    const fetch = deployFetch();
    const { user } = renderApp('/admin?tab=deploy', validSession());

    await user.click(await screen.findByRole('button', { name: 'Deploy latest' }));
    expect(screen.getByText(/database change, which deploying an older/)).toBeInTheDocument();
    await user.type(screen.getByLabelText('Note (optional)'), 'Email fix');
    await user.click(screen.getByRole('button', { name: 'Deploy now' }));

    expect(await screen.findByText('Waiting for the server')).toBeInTheDocument();
    const posted = fetch.mock.calls.find(
      ([url, init]) => url === '/api/admin/deploy' && init?.method === 'POST',
    );
    expect(JSON.parse(String(posted?.[1]?.body))).toEqual({ note: 'Email fix' });

    await user.click(screen.getByRole('button', { name: 'Cancel deploy' }));
    expect(await screen.findByRole('button', { name: 'Deploy latest' })).toBeInTheDocument();
  });

  it('shows each step of a running deploy', async () => {
    deployFetch(() =>
      overview({
        current: deploy({
          id: 2,
          version: 'sha-a91c3e0',
          status: 'RUNNING',
          requestedBy: 'alice',
          finishedAt: null,
          step: 4,
        }),
      }),
    );
    renderApp('/admin?tab=deploy', validSession());

    expect(await screen.findByText('Deploying sha-a91c3e0')).toBeInTheDocument();
    expect(screen.getByText(/Back up the database/)).toHaveTextContent('(done)');
    expect(screen.getByText(/Replace backend 1/)).toHaveTextContent('(now)');
    expect(screen.queryByRole('button', { name: 'Deploy latest' })).not.toBeInTheDocument();
  });

  it('warns and turns the button off while the server helper is quiet', async () => {
    deployFetch(() => overview({ helper: { lastSeenAt: minutesAgo(17), online: false } }));
    renderApp('/admin?tab=deploy', validSession());

    expect(await screen.findByText(/hasn’t checked in since/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Deploy latest' })).toBeDisabled();
  });

  it('says when the site is up to date, and shows a failed deploy', async () => {
    deployFetch(() =>
      overview({
        upToDate: true,
        recent: [
          deploy({
            id: 3,
            version: 'sha-a91c3e0',
            status: 'FAILED',
            requestedBy: 'alice',
            error: 'Stopped at “Replace backend 1”: backend didn’t become healthy.',
          }),
          deploy(),
        ],
      }),
    );
    renderApp('/admin?tab=deploy', validSession());

    expect(await screen.findByText('Up to date')).toBeInTheDocument();
    expect(screen.getByText('Failed')).toBeInTheDocument();
    expect(screen.getByText(/backend didn’t become healthy/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Deploy latest' })).not.toBeInTheDocument();
  });
});
