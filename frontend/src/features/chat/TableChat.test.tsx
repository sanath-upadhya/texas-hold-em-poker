import { act, screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { FakeSocket } from '../../test/fakeSocket';
import {
  alice,
  chatMutes,
  json,
  mockFetch,
  renderApp,
  validSession,
  withLobby,
} from '../../test/helpers';
import { aliceToAct, pennyLane, practiceState, tableState } from '../../test/tableFixtures';

type Calls = { url: string; method: string; body: unknown }[];

function server(state = aliceToAct(), me: Record<string, unknown> = alice) {
  const calls: Calls = [];
  let muted: unknown[] | null = null;
  mockFetch(
    withLobby((url, init) => {
      const method = init.method ?? 'GET';
      calls.push({ url, method, body: init.body ? JSON.parse(String(init.body)) : undefined });
      if (url === '/api/users/me') return json(200, me);
      if (url === '/api/tables') return json(200, [pennyLane]);
      if (url === '/api/tables/socket-ticket')
        return json(201, { ticket: 't', expiresInSeconds: 30 });
      if (url.startsWith('/api/chat/mutes/')) {
        const name = decodeURIComponent(url.split('/').at(-1)!);
        const others = (muted ?? chatMutes.list).filter(
          (m) => (m as { username: string }).username !== name,
        );
        muted =
          method === 'PUT'
            ? [{ username: name, avatar: 'OWL', mutedAt: new Date().toISOString() }, ...others]
            : others;
        return json(200, muted);
      }
      return json(200, state);
    }),
  );
  return calls;
}

async function liveSocket() {
  for (let i = 0; i < 50 && FakeSocket.instances.length === 0; i++) {
    await new Promise((r) => setTimeout(r, 10));
  }
  const ws = FakeSocket.latest();
  act(() => ws.open());
  return ws;
}

const message = (id: number, username: string, text: string) => ({
  id,
  tableId: 1,
  username,
  avatar: 'OWL',
  text,
  sentAt: new Date().toISOString(),
});

/** The desktop side panel (always rendered; CSS hides it on phones). */
const panel = () => screen.getAllByRole('region', { name: 'Table chat' })[0];

describe('table chat', () => {
  beforeEach(() => FakeSocket.install());

  it('shows the history, sends a message and shows replies with a speech bubble', async () => {
    server();
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    act(() => {
      ws.receive({ type: 'state', tableId: 1, state: aliceToAct(), events: [] });
      ws.receive({
        type: 'chatHistory',
        tableId: 1,
        maxLength: 20,
        messages: [message(1, 'bob', 'evening all')],
      });
    });
    expect(await within(panel()).findByText('evening all')).toBeInTheDocument();

    await user.type(
      within(panel()).getByRole('textbox', { name: 'Message the table' }),
      'good luck!',
    );
    await user.click(within(panel()).getByRole('button', { name: 'Send' }));
    expect(ws.sent).toContainEqual(
      expect.objectContaining({ type: 'chat', tableId: 1, text: 'good luck!' }),
    );
    expect(within(panel()).getByRole('textbox', { name: 'Message the table' })).toHaveValue('');

    await user.click(within(panel()).getByRole('button', { name: 'gg' }));
    expect(ws.sent).toContainEqual(expect.objectContaining({ type: 'chat', text: 'gg' }));

    act(() => ws.receive({ type: 'chat', tableId: 1, message: message(2, 'bob', 'nice hand') }));
    expect(within(panel()).getByText('nice hand')).toBeInTheDocument();
    // The bubble over bob's seat, and the phone strip with one new message.
    expect(screen.getAllByText('nice hand')).toHaveLength(3);
    expect(screen.getByRole('button', { name: 'Open table chat, 1 new' })).toBeInTheDocument();

    // The server's limit: a counter near it.
    await user.type(
      within(panel()).getByRole('textbox', { name: 'Message the table' }),
      'a'.repeat(17),
    );
    expect(within(panel()).getByText('3 left')).toBeInTheDocument();
  });

  it('shows why the server refused a message', async () => {
    server();
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    act(() => ws.receive({ type: 'state', tableId: 1, state: aliceToAct(), events: [] }));
    await user.type(
      await within(panel()).findByRole('textbox', { name: 'Message the table' }),
      'hi',
    );
    await user.click(within(panel()).getByRole('button', { name: 'Send' }));
    const sent = ws.sent.at(-1) as { commandId: string };
    act(() =>
      ws.receive({
        type: 'error',
        tableId: 1,
        commandId: sent.commandId,
        message: 'Slow down: wait',
      }),
    );
    expect(within(panel()).getByRole('alert')).toHaveTextContent('Slow down: wait');
  });

  it('mutes a player from their name, hides their lines, and unmutes', async () => {
    const calls = server();
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    act(() => {
      ws.receive({ type: 'state', tableId: 1, state: aliceToAct(), events: [] });
      ws.receive({
        type: 'chatHistory',
        tableId: 1,
        maxLength: 200,
        messages: [message(1, 'bob', 'loud')],
      });
    });
    await user.click(await within(panel()).findByRole('button', { name: 'bob' }));
    await user.click(within(panel()).getByRole('menuitem', { name: 'Mute bob' }));
    expect(calls).toContainEqual({ url: '/api/chat/mutes/bob', method: 'PUT', body: undefined });
    expect(await within(panel()).findByText(/1 message from bob hidden/)).toBeInTheDocument();
    expect(within(panel()).queryByText('loud')).not.toBeInTheDocument();
    expect(within(panel()).getByRole('button', { name: /Muted · 1/ })).toBeInTheDocument();

    await user.click(within(panel()).getByRole('button', { name: 'Unmute' }));
    expect(await within(panel()).findByText('loud')).toBeInTheDocument();
  });

  it('lists the players at the table in the muted view', async () => {
    const calls = server();
    chatMutes.list = [{ username: 'zed', avatar: 'CAT', mutedAt: new Date().toISOString() }];
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    act(() => ws.receive({ type: 'state', tableId: 1, state: aliceToAct(), events: [] }));
    await user.click(await within(panel()).findByRole('button', { name: /Muted · 1/ }));
    const here = within(panel()).getByRole('list', { name: 'At this table' });
    await user.click(within(here).getByRole('button', { name: 'Mute bob' }));
    expect(calls).toContainEqual({ url: '/api/chat/mutes/bob', method: 'PUT', body: undefined });
    expect(within(panel()).getByRole('list', { name: 'Also muted' })).toHaveTextContent('zed');
    await user.click(within(panel()).getByRole('button', { name: 'Back to chat' }));
    expect(within(panel()).getByRole('textbox', { name: 'Message the table' })).toBeInTheDocument();
  });

  it('lets watchers read but not write', async () => {
    server(tableState());
    renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    act(() => ws.receive({ type: 'state', tableId: 1, state: tableState(), events: [] }));
    expect(
      await within(panel()).findByText("You're watching. Take a seat to chat."),
    ).toBeInTheDocument();
    expect(within(panel()).queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('opens as a sheet from the strip on phones', async () => {
    server();
    const { user } = renderApp('/tables/1', validSession());
    await liveSocket();
    await user.click(await screen.findByRole('button', { name: 'Open table chat' }));
    const sheet = screen.getByRole('dialog', { name: 'Table chat' });
    await user.click(within(sheet).getByRole('button', { name: 'Close chat' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('has no chat at practice tables', async () => {
    mockFetch(
      withLobby((url) =>
        url === '/api/users/me'
          ? json(200, alice)
          : url === '/api/tables'
            ? json(200, [])
            : url === '/api/tables/socket-ticket'
              ? json(201, { ticket: 't', expiresInSeconds: 30 })
              : url.startsWith('/api/practice')
                ? json(200, {
                    maxBots: 8,
                    startingBigBlinds: 100,
                    difficulties: [],
                    blinds: [],
                    speeds: [],
                  })
                : json(200, practiceState()),
      ),
    );
    renderApp('/tables/-7', validSession());
    expect(await screen.findByRole('heading', { name: /Practice/ })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Table chat' })).not.toBeInTheDocument();
    expect(screen.queryByText(/Table chat is off/)).not.toBeInTheDocument();
  });

  it('hides chat for a player who turned it off', async () => {
    server(aliceToAct(), { ...alice, showTableChat: false });
    renderApp('/tables/1', validSession());
    expect(await screen.findByText(/Table chat is off/)).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Table chat' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Turn it on' })).toHaveAttribute(
      'href',
      '/profile#table-chat',
    );
  });
});
