import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type {
  BotDifficultyResponse,
  BotHistoryResponse,
  BotsOverviewResponse,
} from '../../core/api/types';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';

const admin: typeof alice = { ...alice, role: 'ADMIN' };

const difficulty = (over: Partial<BotDifficultyResponse>): BotDifficultyResponse => ({
  difficulty: 'EASY',
  name: 'Easy',
  brain: 'RULES',
  goal: 'people win 10 to 30 bb/100',
  handsThisWeek: 0,
  peopleBbPer100: null,
  tunedVersion: 0,
  tunedAt: null,
  ...over,
});

const overview = (over: Partial<BotsOverviewResponse> = {}): BotsOverviewResponse => ({
  difficulties: [
    difficulty({ handsThisWeek: 1_904, peopleBbPer100: 18.2 }),
    difficulty({
      difficulty: 'MEDIUM',
      name: 'Medium',
      brain: 'TUNED',
      goal: 'about break-even',
      tunedVersion: 3,
      tunedAt: '2026-12-05T04:00:00Z',
    }),
    difficulty({
      difficulty: 'HARD',
      name: 'Hard',
      brain: 'TUNED',
      goal: 'win as much as it can',
      handsThisWeek: 812,
      peopleBbPer100: -6.4,
    }),
  ],
  tuning: {
    enabled: true,
    paused: false,
    schedule: 'Every night at 4:00 AM UTC',
    lastRunAt: '2026-12-05T04:00:00Z',
    runningSince: null,
    lastRun: [
      {
        difficulty: 'EASY',
        outcome: 'NO_CHANGE',
        detail: 'On target: people win +18.2 bb/100',
        version: null,
        hands: 1_904,
      },
    ],
  },
  modelAvailable: false,
  model: null,
  modelServers: [],
  ...over,
});

const server = (node: string, modelVersion: number | null, error: string | null = null) => ({
  node,
  modelVersion,
  loadedAt: modelVersion === null ? null : '2026-12-06T01:00:00Z',
  error,
  errorAt: error === null ? null : '2026-12-06T01:12:00Z',
  fallbacks24h: 0,
});

const withModel = (servers = [server('backend-1', 3), server('backend-2', 3)]) =>
  overview({
    modelAvailable: true,
    model: {
      tag: 'bot-model-v3',
      version: 3,
      publishedAt: '2026-12-02T15:00:00Z',
      selfPlayHands: 6_100_000,
      headsUpBbPer100: 8.1,
      sixHandedBbPer100: 5.4,
      testHands: 200_000,
      fallbacks24h: 1_284,
    },
    modelServers: servers,
  });

const history: BotHistoryResponse = {
  difficulty: 'MEDIUM',
  name: 'Medium',
  brain: 'TUNED',
  goal: 'about break-even',
  latestVersion: 2,
  versions: [
    {
      version: 2,
      source: 'TUNING',
      createdAt: '2026-12-05T04:00:00Z',
      changes: [
        { param: 'BLUFF_RATE', description: 'Bluffs when checked to', from: 0.08, to: 0.088 },
      ],
      handsUsed: 3_412,
      testResult: 'Beat v1 by 2.1 bb/100 in 10,000 test hands',
      rolledBackTo: null,
      createdBy: null,
      note: null,
      latest: true,
    },
    {
      version: 1,
      source: 'TUNING',
      createdAt: '2026-12-04T04:00:00Z',
      changes: [],
      handsUsed: 2_100,
      testResult: null,
      rolledBackTo: null,
      createdBy: null,
      note: null,
      latest: false,
    },
    {
      version: 0,
      source: 'RULES',
      createdAt: null,
      changes: [],
      handsUsed: 0,
      testResult: null,
      rolledBackTo: null,
      createdBy: null,
      note: null,
      latest: false,
    },
  ],
};

function botsFetch(base: () => BotsOverviewResponse = overview) {
  return mockFetch(
    withLobby((url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/admin/bots' && method === 'GET') return json(200, base());
      if (url === '/api/admin/bots/brains') {
        const body = JSON.parse(String(init?.body)) as { difficulties: string[]; brain: string };
        const o = base();
        return json(200, {
          ...o,
          difficulties: o.difficulties.map((d) =>
            body.difficulties.includes(d.difficulty) ? { ...d, brain: body.brain } : d,
          ),
        });
      }
      if (url === '/api/admin/bots/tuning/run')
        return json(
          200,
          overview({ tuning: { ...overview().tuning, runningSince: '2026-12-06T01:31:00Z' } }),
        );
      if (url === '/api/admin/bots/tuning')
        return json(200, overview({ tuning: { ...overview().tuning, paused: true } }));
      if (url === '/api/admin/bots/MEDIUM/history') return json(200, history);
      if (url === '/api/admin/bots/MEDIUM/rollback') return json(200, history);
      if (url.startsWith('/api/admin/users?'))
        return json(200, { users: [], page: 0, pageSize: 25, total: 0 });
      if (url.startsWith('/api/admin/actions')) return json(200, { actions: [], nextBefore: null });
      return json(200, admin);
    }),
  );
}

const sent = (fetch: ReturnType<typeof mockFetch>, method: string) =>
  fetch.mock.calls
    .filter(([, init]) => (init?.method ?? 'GET') === method)
    .map(([url, init]) => ({ url: String(url), body: JSON.parse(String(init?.body)) }));

describe('Admin Bots tab', () => {
  beforeEach(() => localStorage.clear());

  it("shows each difficulty's brain, this week's results and the last tuning run", async () => {
    botsFetch();
    const { user } = renderApp('/admin', validSession());

    await user.click(await screen.findByRole('tab', { name: 'Bots' }));

    expect(await screen.findByText('People win +18.2 bb/100')).toBeInTheDocument();
    expect(screen.getByText('Bots win +6.4 bb/100')).toBeInTheDocument();
    expect(screen.getByText(/Tuned v3/)).toBeInTheDocument();
    expect(screen.getByText('On target: people win +18.2 bb/100')).toBeInTheDocument();
    const medium = screen.getByRole('group', { name: 'Medium bots brain' });
    expect(within(medium).getByRole('button', { name: 'Tuned' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(within(medium).getByRole('button', { name: 'Model' })).toBeDisabled();
    expect(screen.getByText('No trained model yet.')).toBeInTheDocument();
  });

  it('switches a difficulty only after confirming, with the reason', async () => {
    const fetch = botsFetch();
    const { user } = renderApp('/admin?tab=bots', validSession());

    const hard = await screen.findByRole('group', { name: 'Hard bots brain' });
    await user.click(within(hard).getByRole('button', { name: 'Rules' }));
    const form = screen.getByRole('form', { name: 'Switch Hard bots to Rules?' });
    expect(sent(fetch, 'PUT')).toEqual([]);

    await user.type(within(form).getByLabelText('Reason (optional)'), 'Too strong');
    await user.click(within(form).getByRole('button', { name: 'Switch to Rules' }));

    expect(await screen.findAllByText(/Rules as shipped/)).toHaveLength(2);
    expect(sent(fetch, 'PUT')).toEqual([
      {
        url: '/api/admin/bots/brains',
        body: { difficulties: ['HARD'], brain: 'RULES', reason: 'Too strong' },
      },
    ]);
    expect(screen.queryByRole('form')).not.toBeInTheDocument();
  });

  it('switches every difficulty at once, sending only the ones that change', async () => {
    const fetch = botsFetch();
    const { user } = renderApp('/admin?tab=bots', validSession());

    const all = await screen.findByRole('group', { name: 'Set every difficulty to' });
    await user.click(within(all).getByRole('button', { name: 'Tuned' }));
    await user.click(screen.getByRole('button', { name: 'Switch to Tuned' }));

    await screen.findByText('Set every difficulty to');
    expect(sent(fetch, 'PUT')[0]?.body).toEqual({ difficulties: ['EASY'], brain: 'TUNED' });
  });

  it('offers Model once a model is loaded and shows what it is', async () => {
    const fetch = botsFetch(() => withModel());
    const { user } = renderApp('/admin?tab=bots', validSession());

    expect(
      await screen.findByText('Model v3 · trained Dec 2 · 6.1 million self-play hands'),
    ).toBeInTheDocument();
    expect(screen.getByText('+8.1 bb/100')).toBeInTheDocument();
    expect(screen.getByText('+5.4 bb/100')).toBeInTheDocument();
    expect(screen.getByText('200,000')).toBeInTheDocument();
    expect(screen.getByText('backend-1, backend-2')).toBeInTheDocument();
    expect(screen.getByText('1,284 moves')).toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();

    const hard = screen.getByRole('group', { name: 'Hard bots brain' });
    await user.click(within(hard).getByRole('button', { name: 'Model' }));
    const form = screen.getByRole('form', { name: 'Switch Hard bots to Model?' });
    await user.click(within(form).getByRole('button', { name: 'Switch to Model' }));

    expect(await screen.findByText('Model v3')).toBeInTheDocument();
    expect(sent(fetch, 'PUT')[0]?.body).toEqual({ difficulties: ['HARD'], brain: 'MODEL' });
  });

  it('warns when a server has no model and its bots play Tuned', async () => {
    const missing = () => {
      const o = withModel([
        server('backend-1', 3),
        server('backend-2', null, 'Model bot-model-v3 didn’t load: bad file'),
      ]);
      return {
        ...o,
        difficulties: o.difficulties.map((d) =>
          d.difficulty === 'HARD' ? { ...d, brain: 'MODEL' as const } : d,
        ),
      };
    };
    botsFetch(missing);
    renderApp('/admin?tab=bots', validSession());

    const banner = await screen.findByRole('status');
    expect(banner).toHaveTextContent('The trained model isn’t loaded on backend-2.');
    expect(banner).toHaveTextContent('Hard bots there are playing with Tuned until it loads.');
    expect(banner).toHaveTextContent('Model bot-model-v3 didn’t load: bad file');
    expect(screen.getByText('Model v3 · using Tuned on backend-2')).toBeInTheDocument();
    expect(screen.getByText('backend-1 only')).toBeInTheDocument();
  });

  it('pauses the nightly tuning', async () => {
    const fetch = botsFetch();
    const { user } = renderApp('/admin?tab=bots', validSession());

    await user.click(await screen.findByRole('switch', { name: 'Nightly tuning' }));

    expect(await screen.findByText(/^Paused\. Tuned bots keep/)).toBeInTheDocument();
    expect(sent(fetch, 'PUT')).toEqual([{ url: '/api/admin/bots/tuning', body: { paused: true } }]);
  });

  it('runs tuning now and shows it running', async () => {
    const fetch = botsFetch();
    const { user } = renderApp('/admin?tab=bots', validSession());

    await user.click(await screen.findByRole('button', { name: 'Run tuning now' }));

    expect(await screen.findByText(/^Running now, started/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Running…' })).toBeDisabled();
    expect(
      fetch.mock.calls.filter(
        ([url, init]) => url === '/api/admin/bots/tuning/run' && init?.method === 'POST',
      ),
    ).toHaveLength(1);
  });

  it('offers no run while tuning is paused', async () => {
    const fetch = botsFetch();
    const { user } = renderApp('/admin?tab=bots', validSession());

    await user.click(await screen.findByRole('switch', { name: 'Nightly tuning' }));

    expect(await screen.findByText('Resume tuning to run it now.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Run tuning now' })).toBeDisabled();
    expect(fetch.mock.calls.some(([url]) => url === '/api/admin/bots/tuning/run')).toBe(false);
  });

  it('shows the tuning history and rolls back to an older version', async () => {
    const fetch = botsFetch();
    const { user } = renderApp('/admin?tab=bots', validSession());

    const medium = (await screen.findByRole('heading', { name: 'Medium' })).parentElement!
      .parentElement!;
    await user.click(within(medium).getByRole('link', { name: 'History' }));

    expect(await screen.findByText('Medium bots: tuning history')).toBeInTheDocument();
    expect(screen.getByText('Bluffs when checked to: 0.08 → 0.088')).toBeInTheDocument();
    expect(screen.getByText('The numbers the bots shipped with (Rules)')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Roll back to v2' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Roll back to v1' }));
    await user.click(screen.getByRole('button', { name: 'Roll back' }));

    await screen.findByRole('button', { name: 'Roll back to v1' });
    expect(sent(fetch, 'POST')).toEqual([
      { url: '/api/admin/bots/MEDIUM/rollback', body: { version: 1 } },
    ]);
  });
});
