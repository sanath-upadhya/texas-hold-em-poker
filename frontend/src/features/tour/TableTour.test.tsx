import { act, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { FakeSocket } from '../../test/fakeSocket';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import { aliceToAct, pennyLane, tableState } from '../../test/tableFixtures';

/** Seen the lobby tour, not yet the table one. */
const newAtTables = { ...alice, toursSeen: ['lobby'] };

function server(state: ReturnType<typeof tableState>, user = newAtTables) {
  return mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    if (url === '/api/users/me/tours/table' && method === 'PUT') {
      return json(200, { ...user, toursSeen: [...user.toursSeen, 'table'] });
    }
    if (url === '/api/users/me') return json(200, user);
    if (url === '/api/tables') return json(200, [pennyLane]);
    if (url === '/api/tables/socket-ticket')
      return json(201, { ticket: 't', expiresInSeconds: 30 });
    if (url === '/api/tables/1') return json(200, state);
    return json(200, state);
  });
}

async function liveSocket() {
  for (let i = 0; i < 50 && FakeSocket.instances.length === 0; i++) {
    await new Promise((r) => setTimeout(r, 10));
  }
  const ws = FakeSocket.latest();
  act(() => ws.open());
  return ws;
}

describe('table tour', () => {
  beforeEach(() => FakeSocket.install());

  it('is offered the first time at a table, and tells a watcher how to sit down', async () => {
    const fetch = server(tableState());
    const { user } = renderApp('/tables/1', validSession());

    expect(await screen.findByText('First time at a table?')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Show me around' }));

    expect(await screen.findByRole('dialog', { name: 'The table' })).toHaveTextContent(
      'Tap an empty seat',
    );
    // A watcher has no cards or seat buttons: those steps are left out.
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(await screen.findByRole('dialog', { name: 'Table chat' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Skip tour' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(
      fetch.mock.calls.some(
        ([url, init]) => url === '/api/users/me/tours/table' && init?.method === 'PUT',
      ),
    ).toBe(true);
  });

  it("steps aside while it's the player's turn on the clock", async () => {
    server(tableState());
    const { user } = renderApp('/tables/1', validSession());
    await user.click(await screen.findByRole('button', { name: 'Show me around' }));
    expect(await screen.findByRole('dialog', { name: 'The table' })).toBeInTheDocument();
    const ws = await liveSocket();

    act(() => ws.receive({ type: 'state', tableId: 1, state: aliceToAct(), events: [] }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Fold/ })).toBeInTheDocument();

    // Moved: the tour comes back where it was.
    act(() =>
      ws.receive({
        type: 'state',
        tableId: 1,
        state: aliceToAct({
          legalActions: { ...aliceToAct().legalActions, yourTurn: false },
        }),
        events: [],
      }),
    );
    expect(await screen.findByRole('dialog', { name: 'The table' })).toBeInTheDocument();
  });

  it("doesn't start by itself once seen, but ? at the top starts it", async () => {
    server(tableState(), alice);
    const { user } = renderApp('/tables/1', validSession());

    await user.click(await screen.findByRole('button', { name: 'Tour this page' }));

    expect(await screen.findByRole('dialog', { name: 'The table' })).toBeInTheDocument();
    expect(screen.queryByText('First time at a table?')).not.toBeInTheDocument();
  });

  it("isn't offered in the middle of a hand at a real table", async () => {
    server(aliceToAct({ legalActions: { ...aliceToAct().legalActions, yourTurn: false } }));
    renderApp('/tables/1', validSession());

    expect(await screen.findByRole('heading', { name: 'Penny Lane' })).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 50));
    expect(screen.queryByText('First time at a table?')).not.toBeInTheDocument();
  });
});
