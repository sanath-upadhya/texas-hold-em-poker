import { fireEvent, screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import { practiceOptions } from '../../test/tableFixtures';

type Calls = { url: string; method: string; body: unknown }[];

function server({ current = false } = {}) {
  const calls: Calls = [];
  mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
    calls.push({ url, method, body });
    if (url === '/api/users/me') return json(200, alice);
    if (url === '/api/practice/options') return json(200, practiceOptions);
    if (url === '/api/practice' && method === 'GET')
      return current
        ? json(200, { tableId: -3 })
        : json(404, { status: 404, detail: 'No practice table' });
    if (url === '/api/practice' && method === 'POST') return json(201, { tableId: -4 });
    return json(200, {});
  });
  return calls;
}

describe('PracticePage', () => {
  it('starts a table with the chosen bots, blinds and clock', async () => {
    const calls = server();
    const { user, router } = renderApp('/practice', validSession());

    expect(await screen.findByRole('heading', { name: 'Practice' })).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'Practice' })[0]).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(
      within(await screen.findByRole('list', { name: 'Bots' })).getAllByRole('listitem'),
    ).toHaveLength(5);
    expect(screen.getByText(/Everyone starts with 1,000 practice chips/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Hard' }));
    expect(screen.getByRole('button', { name: 'Hard' })).toHaveAttribute('aria-pressed', 'true');

    await user.click(screen.getByRole('button', { name: 'Fewer bots' }));
    await user.click(screen.getByRole('button', { name: 'Fewer bots' }));
    await user.click(screen.getByRole('button', { name: '50/100' }));
    await user.click(screen.getByRole('button', { name: 'Relaxed' }));
    expect(screen.getByText('No clock: take as long as you like')).toBeInTheDocument();
    expect(screen.getByText(/Everyone starts with 10,000 practice chips/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Start practice' }));
    expect(calls).toContainEqual({
      url: '/api/practice',
      method: 'POST',
      body: {
        levelId: 'high',
        speed: 'relaxed',
        bots: [
          { difficulty: 'HARD', style: 50 },
          { difficulty: 'HARD', style: 50 },
          { difficulty: 'HARD', style: 50 },
        ],
      },
    });
    expect(router.state.location.pathname).toBe('/tables/-4');
  });

  it('sets every bot’s style with the slider', async () => {
    const calls = server();
    const { user } = renderApp('/practice', validSession());
    const slider = await screen.findByRole('slider', { name: 'Style, cautious to aggressive' });
    expect(slider).toHaveValue('50');

    fireEvent.change(slider, { target: { value: '80' } });
    expect(slider).toHaveValue('80');
    expect(screen.getAllByText('Aggressive').length).toBeGreaterThan(1);

    await user.click(screen.getByRole('button', { name: 'Start practice' }));
    const start = calls.find((c) => c.method === 'POST' && c.url === '/api/practice')!;
    const { bots } = start.body as { bots: { style: number }[] };
    expect(bots.every((b) => b.style === 80)).toBe(true);
  });

  it('mixes the bots up, and a difficulty pick makes them all the same again', async () => {
    const calls = server();
    const { user } = renderApp('/practice', validSession());
    await user.click(await screen.findByRole('button', { name: /Mix em up/ }));
    expect(screen.getByText('Mixed')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Easy' })).toHaveAttribute('aria-pressed', 'false');

    await user.click(screen.getByRole('button', { name: 'Easy' }));
    expect(screen.queryByText('Mixed')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Mix em up/ }));
    await user.click(screen.getByRole('button', { name: 'Start practice' }));
    const mixed = calls.find((c) => c.method === 'POST' && c.url === '/api/practice')?.body as {
      bots: { difficulty: string; style: number }[];
    };
    expect(mixed.bots).toHaveLength(5);
    expect(
      mixed.bots.every(
        (b) => ['EASY', 'MEDIUM', 'HARD'].includes(b.difficulty) && b.style % 5 === 0,
      ),
    ).toBe(true);
  });

  it('offers to go back to a practice table that is still running', async () => {
    server({ current: true });
    renderApp('/practice', validSession());
    expect(await screen.findByRole('link', { name: 'Back to your table' })).toHaveAttribute(
      'href',
      '/tables/-3',
    );
    expect(screen.getByText('This ends the practice table you have now.')).toBeInTheDocument();
  });
});
