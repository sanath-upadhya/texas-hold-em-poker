import { act, screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { FakeSocket } from '../../test/fakeSocket';
import { alice, json, mockFetch, renderApp, validSession } from '../../test/helpers';
import {
  aliceToAct,
  pennyLane,
  practiceOptions,
  practiceState,
  seat,
  tableState,
} from '../../test/tableFixtures';

type Calls = { url: string; method: string; body: unknown }[];

/** Answers the table page's requests; records the rest. */
function server(state = tableState()) {
  const calls: Calls = [];
  const fetch = mockFetch((url, init) => {
    const method = init.method ?? 'GET';
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
    calls.push({ url, method, body });
    if (url === '/api/users/me') return json(200, alice);
    if (url === '/api/tables') return json(200, [pennyLane]);
    if (url === '/api/tables/socket-ticket')
      return json(201, { ticket: 't', expiresInSeconds: 30 });
    if (url === '/api/tables/1' && method === 'GET') return json(200, state);
    if (url === '/api/tables/99') return json(404, { status: 404, detail: 'No table 99' });
    if (url === '/api/tables/levels' || url === '/api/tables/speeds') return json(200, []);
    return json(200, state);
  });
  return { calls, fetch };
}

/** The socket opened by the page, connected. */
async function liveSocket() {
  await waitUntil(() => FakeSocket.instances.length > 0);
  const ws = FakeSocket.latest();
  act(() => ws.open());
  return ws;
}

async function waitUntil(check: () => boolean) {
  for (let i = 0; i < 50 && !check(); i++) await new Promise((r) => setTimeout(r, 10));
  if (!check()) throw new Error('timed out');
}

function push(ws: FakeSocket, state: ReturnType<typeof tableState>, events: unknown[] = []) {
  act(() => ws.receive({ type: 'state', tableId: 1, state, events }));
}

describe('TablePage', () => {
  beforeEach(() => FakeSocket.install());

  it('shows the table and lets a watcher pick a seat and buy in', async () => {
    const { calls } = server();
    const { user } = renderApp('/tables/1', validSession());

    expect(await screen.findByRole('heading', { name: 'Penny Lane' })).toBeInTheDocument();
    expect(
      screen.getByText(/Blinds 1\/2 · Normal 30 s · Waiting for the next hand/),
    ).toBeInTheDocument();
    expect(screen.getByRole('group', { name: /^bob, 200 chips/ })).toBeInTheDocument();
    const ws = await liveSocket();
    expect(ws.sent).toContainEqual({ type: 'subscribe', tableId: 1 });

    await user.click(screen.getByRole('button', { name: 'Sit in seat 3' }));
    const form = screen.getByRole('form', { name: 'Buy in' });
    const amount = within(form).getByRole('spinbutton', { name: 'Buy-in' });
    expect(amount).toHaveValue(200);
    await user.clear(amount);
    await user.type(amount, '20');
    expect(within(form).getByText('Between 40 and 200')).toBeInTheDocument();
    expect(within(form).getByRole('button', { name: /Buy in/ })).toBeDisabled();

    await user.clear(amount);
    await user.type(amount, '150');
    await user.click(within(form).getByRole('button', { name: 'Buy in 150' }));
    expect(calls).toContainEqual({
      url: '/api/tables/1/seats',
      method: 'POST',
      body: { seat: 2, buyIn: 150 },
    });
  });

  it('plays a turn: call, and raise with a preset', async () => {
    const { calls } = server(aliceToAct());
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    push(ws, aliceToAct());

    const hand = await screen.findByRole('region', { name: 'Your hand' });
    expect(within(hand).getByRole('img', { name: 'Ace of spades' })).toBeInTheDocument();
    expect(within(hand).getByText('Your turn · 0:30')).toBeInTheDocument();

    await user.click(within(hand).getByRole('button', { name: 'Call 1' }));
    expect(calls.at(-1)).toEqual({
      url: '/api/tables/1/actions',
      method: 'POST',
      body: { type: 'CALL' },
    });

    await user.click(within(hand).getByRole('button', { name: 'Raise' }));
    await user.click(within(hand).getByRole('button', { name: /^Pot/ }));
    await user.click(within(hand).getByRole('button', { name: 'Raise to 6' }));
    expect(calls.at(-1)).toEqual({
      url: '/api/tables/1/actions',
      method: 'POST',
      body: { type: 'RAISE', amount: 6 },
    });
  });

  it('shows who won the last hand until the next one starts', async () => {
    server(aliceToAct());
    renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    push(ws, aliceToAct(), [{ type: 'HandStarted', handNumber: 1, buttonSeat: 2 }]);
    push(
      ws,
      tableState({
        yourSeat: 2,
        seats: [seat({ stack: 196 }), seat({ seat: 2, name: 'alice', playerId: 'a', stack: 204 })],
      }),
      [
        { type: 'ActionTaken', seat: 0, action: 'FOLD', added: 0, streetBet: 2, stack: 196 },
        { type: 'PotAwarded', potIndex: 0, amount: 8, eligibleSeats: [2], winnings: { '2': 8 } },
        { type: 'HandEnded', handNumber: 1 },
      ],
    );
    expect(await screen.findByText('You win 8')).toBeInTheDocument();
    expect(
      screen.getByRole('group', { name: /alice \(you\), 204 chips.*won 8/ }),
    ).toBeInTheDocument();
  });

  it('offers to show the cards nobody saw, and shows what others mucked', async () => {
    const { calls } = server(aliceToAct());
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    push(ws, aliceToAct(), [{ type: 'HandStarted', handNumber: 1, buttonSeat: 2 }]);
    const ended = (canShowCards: boolean) =>
      tableState({
        yourSeat: 2,
        canShowCards,
        seats: [seat({ stack: 210 }), seat({ seat: 2, name: 'alice', playerId: 'a', stack: 190 })],
      });
    push(ws, ended(true), [
      { type: 'HandShown', seat: 0, cards: ['Jc', 'Jd'], rank: 'ONE_PAIR', bestFive: [] },
      { type: 'HandMucked', seat: 2 },
      { type: 'PotAwarded', potIndex: 0, amount: 20, eligibleSeats: [0, 2], winnings: { '0': 20 } },
      { type: 'HandEnded', handNumber: 1 },
    ]);
    expect(
      await screen.findByRole('group', { name: /alice \(you\), 190 chips, Mucked/ }),
    ).toBeInTheDocument();
    expect(screen.getByText('You mucked, so nobody saw your cards.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Show my cards' }));
    expect(calls.at(-1)).toEqual({
      url: '/api/tables/1/show-cards',
      method: 'POST',
      body: undefined,
    });
    push(ws, ended(false), [
      { type: 'CardsShown', handNumber: 1, seat: 2, cards: ['7c', '2d'], rank: 'HIGH_CARD' },
    ]);
    await waitUntil(() => !screen.queryByRole('button', { name: 'Show my cards' }));
    expect(screen.getByRole('group', { name: /alice \(you\), 190 chips$/ })).toBeInTheDocument();
  });

  it('leaves after the hand when asked during one', async () => {
    const { calls } = server(aliceToAct());
    const { user } = renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    push(ws, aliceToAct({ legalActions: { ...aliceToAct().legalActions, yourTurn: false } }));

    await user.click(await screen.findByRole('button', { name: 'Leave after this hand' }));
    expect(calls.some((c) => c.method === 'DELETE')).toBe(false);

    push(ws, tableState({ yourSeat: 2, seats: [seat({ seat: 2, name: 'alice', playerId: 'a' })] }));
    await waitUntil(() => calls.some((c) => c.method === 'DELETE'));
    expect(calls.find((c) => c.method === 'DELETE')?.url).toBe('/api/tables/1/seats/me');
  });

  describe('the browser Back button', () => {
    const betweenHands = () =>
      tableState({
        yourSeat: 2,
        seats: [seat(), seat({ seat: 2, name: 'alice', playerId: 'alice-id' })],
      });
    const back = (router: ReturnType<typeof renderApp>['router']) =>
      act(() => void router.navigate(-1));

    it('asks before leaving a seat, and Stay keeps it', async () => {
      const { calls } = server(betweenHands());
      const { router, user } = renderApp(['/lobby', '/tables/1'], validSession());
      push(await liveSocket(), betweenHands());
      await screen.findByRole('region', { name: 'Your hand' });

      await back(router);
      const dialog = await screen.findByRole('alertdialog', { name: 'Leave the table?' });
      expect(dialog).toHaveTextContent("You'll give up your seat");
      expect(within(dialog).getByRole('button', { name: 'Stay' })).toHaveFocus();

      await user.click(within(dialog).getByRole('button', { name: 'Stay' }));
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/tables/1');
      expect(calls.some((c) => c.method === 'DELETE')).toBe(false);
    });

    it('stands up and goes back on Leave', async () => {
      const { calls } = server(betweenHands());
      const { router, user } = renderApp(['/lobby', '/tables/1'], validSession());
      push(await liveSocket(), betweenHands());
      await screen.findByRole('region', { name: 'Your hand' });

      await back(router);
      await user.click(await screen.findByRole('button', { name: 'Leave' }));
      expect(calls.find((c) => c.method === 'DELETE')?.url).toBe('/api/tables/1/seats/me');
      await waitUntil(() => router.state.location.pathname === '/lobby');
    });

    it('during a hand, leaves when it ends and then goes back', async () => {
      const { calls } = server(aliceToAct());
      const { router, user } = renderApp(['/lobby', '/tables/1'], validSession());
      const ws = await liveSocket();
      push(ws, aliceToAct());
      await screen.findByRole('region', { name: 'Your hand' });

      await back(router);
      const dialog = await screen.findByRole('alertdialog', { name: 'Leave the table?' });
      expect(dialog).toHaveTextContent("You're in this hand");
      await user.click(within(dialog).getByRole('button', { name: 'Leave after this hand' }));
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/tables/1');
      expect(screen.getByRole('button', { name: 'Leaving after this hand' })).toBeInTheDocument();
      expect(calls.some((c) => c.method === 'DELETE')).toBe(false);

      push(ws, betweenHands());
      await waitUntil(() => calls.some((c) => c.method === 'DELETE'));
      await waitUntil(() => router.state.location.pathname === '/lobby');
    });

    it('goes straight back when only watching', async () => {
      server();
      const { router } = renderApp(['/lobby', '/tables/1'], validSession());
      push(await liveSocket(), tableState());
      await screen.findByText('Pick an empty seat to join the game.');

      await back(router);
      await waitUntil(() => router.state.location.pathname === '/lobby');
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    });
  });

  it('warns before closing or reloading the page mid-hand only', async () => {
    server(aliceToAct());
    renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    push(ws, aliceToAct());
    await screen.findByRole('region', { name: 'Your hand' });
    const unload = () => {
      const event = new Event('beforeunload', { cancelable: true });
      window.dispatchEvent(event);
      return event.defaultPrevented;
    };
    expect(unload()).toBe(true);

    push(ws, tableState({ yourSeat: 2, seats: [seat({ seat: 2, name: 'alice', playerId: 'a' })] }));
    await waitUntil(() => !unload());
  });

  it('says when the connection drops', async () => {
    server();
    renderApp('/tables/1', validSession());
    const ws = await liveSocket();
    act(() => ws.drop());
    expect(await screen.findByText('Connection lost. Reconnecting…')).toBeInTheDocument();
  });

  it('says so when the table does not exist', async () => {
    server();
    renderApp('/tables/99', validSession());
    expect(await screen.findByText("This table doesn't exist or has closed.")).toBeInTheDocument();
  });
});

describe('TablePage at a practice table', () => {
  beforeEach(() => FakeSocket.install());

  function practiceServer(state = practiceState()) {
    const calls: Calls = [];
    mockFetch((url, init) => {
      const method = init.method ?? 'GET';
      const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
      calls.push({ url, method, body });
      if (url === '/api/users/me') return json(200, alice);
      if (url === '/api/tables') return json(200, []);
      if (url === '/api/practice/options') return json(200, practiceOptions);
      if (url === '/api/tables/socket-ticket')
        return json(201, { ticket: 't', expiresInSeconds: 30 });
      if (url === '/api/tables/-7') return json(200, state);
      if (url === '/api/tables/-8')
        return json(404, { status: 404, detail: 'This practice table has ended' });
      if (url === '/api/practice' && method === 'DELETE')
        return new Response(null, { status: 204 });
      if (url === '/api/practice/rebuy') return json(200, practiceState());
      if (url === '/api/practice/coach') return json(200, { on: false, table: null });
      if (url === '/api/practice/options') return json(200, practiceOptions);
      return json(404, { status: 404, detail: 'No practice table' });
    });
    return calls;
  }

  it('shows practice chips, tags the bots, and ends the table', async () => {
    const calls = practiceServer();
    const { user, router } = renderApp(['/practice', '/tables/-7'], validSession());

    expect(await screen.findByRole('heading', { name: 'Practice · 2 bots' })).toBeInTheDocument();
    expect(screen.getByText('Practice')).toBeInTheDocument();
    expect(screen.queryByText('Balance')).not.toBeInTheDocument();
    expect(screen.getByText(/Relaxed, no clock/)).toBeInTheDocument();
    expect(screen.getByRole('group', { name: /^Ace \(bot\), 1,000 chips/ })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to practice' })).toHaveAttribute(
      'href',
      '/practice',
    );
    expect(screen.queryByRole('button', { name: 'Leave seat' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'End practice' }));
    expect(calls).toContainEqual({ url: '/api/practice', method: 'DELETE', body: undefined });
    expect(router.state.location.pathname).toBe('/practice');
  });

  it('offers a free rebuy when out of practice chips', async () => {
    const busted = practiceState();
    busted.seats[0] = { ...busted.seats[0], stack: 0 };
    const calls = practiceServer(busted);
    const { user } = renderApp('/tables/-7', validSession());

    expect(await screen.findByText("You're out of practice chips")).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: 'Rebuy 1,000' }));
    expect(calls).toContainEqual({ url: '/api/practice/rebuy', method: 'POST', body: undefined });
  });

  it('says when a practice table has ended', async () => {
    practiceServer();
    renderApp('/tables/-8', validSession());
    expect(await screen.findByText('This practice table has ended.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Start a new one' })).toHaveAttribute(
      'href',
      '/practice',
    );
  });

  const hint = {
    handNumber: 3,
    street: 'FLOP',
    winPercent: 72,
    neededPercent: 25,
    move: 'RAISE' as const,
    amount: 130,
    reason: 'VALUE_RAISE' as const,
    made: 'TOP_PAIR' as const,
    draw: 'NONE' as const,
    startingTopPercent: 6,
    opponents: 1,
    pot: 120,
    callAmount: 40,
    reads: [{ seat: 2, name: 'Nova', topPercent: 45 }],
  };
  const yourTurn = {
    handNumber: 3,
    street: 'FLOP',
    board: ['Jd', '8c', '3s'],
    potTotal: 120,
    currentBet: 40,
    toActSeat: 0,
    legalActions: {
      yourTurn: true,
      canCheck: false,
      callAmount: 40,
      canRaise: true,
      minRaiseTo: 80,
      maxRaiseTo: 1000,
    },
  };

  it('shows the coach on your turn, with why, and a note after your move', async () => {
    const earlier = {
      handNumber: 3,
      street: 'PRE_FLOP',
      played: 'CALL' as const,
      amount: 10,
      suggested: 'CALL' as const,
      suggestedAmount: 10,
      verdict: 'GOOD' as const,
      cost: 0,
      winPercent: 40,
      neededPercent: 20,
    };
    practiceServer(practiceState({ ...yourTurn, coach: { on: true, hint, note: earlier } }));
    const { user } = renderApp('/tables/-7', validSession());

    const box = await screen.findByRole('region', { name: 'Coach hint' });
    expect(within(box).getByText('Coach: raise to 130')).toBeInTheDocument();
    expect(within(box).getByText('Top pair')).toBeInTheDocument();
    expect(within(box).getByText('72%')).toBeInTheDocument();
    expect(within(box).getByText('25%')).toBeInTheDocument();
    expect(within(box).getByText('Good call')).toBeInTheDocument();
    await user.click(within(box).getByRole('button', { name: 'Why?' }));
    expect(
      within(box).getByText(
        /Nova likely holds about the best 45% of hands.*Calling 40 to win 160 needs 25 in 100/,
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'Coach' })).toHaveAttribute('aria-checked', 'true');

    const ws = await liveSocket();
    act(() =>
      ws.receive({
        type: 'state',
        tableId: -7,
        events: [],
        state: practiceState({
          handNumber: 3,
          street: 'FLOP',
          coach: {
            on: true,
            hint: null,
            note: {
              handNumber: 3,
              street: 'FLOP',
              played: 'CALL',
              amount: 40,
              suggested: 'RAISE',
              suggestedAmount: 130,
              verdict: 'COULD_BE_BETTER',
              cost: 0,
              winPercent: 72,
              neededPercent: 25,
            },
          },
        }),
      }),
    );
    expect(screen.queryByRole('region', { name: 'Coach hint' })).not.toBeInTheDocument();
    const note = screen.getByRole('region', { name: 'Coach note on your last move' });
    expect(within(note).getByText('Could be better: you called')).toBeInTheDocument();
    expect(within(note).getByText(/The coach suggested you raise to 130/)).toBeInTheDocument();
  });

  it('turns the coach off from the header', async () => {
    const calls = practiceServer(
      practiceState({ ...yourTurn, coach: { on: true, hint, note: null } }),
    );
    const { user } = renderApp('/tables/-7', validSession());

    await screen.findByRole('region', { name: 'Coach hint' });
    await user.click(screen.getByRole('switch', { name: 'Coach' }));
    expect(calls).toContainEqual({
      url: '/api/practice/coach',
      method: 'PUT',
      body: { on: false },
    });
    expect(screen.getByRole('switch', { name: 'Coach' })).toHaveAttribute('aria-checked', 'false');
    expect(screen.queryByRole('region', { name: 'Coach hint' })).not.toBeInTheDocument();
  });
});
