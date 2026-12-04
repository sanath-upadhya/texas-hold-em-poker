import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeSocket } from '../../test/fakeSocket';
import { createTableConnection } from './tableConnection';

function setup() {
  let tickets = 0;
  const getTicket = vi.fn(async () => `ticket-${++tickets}`);
  const connection = createTableConnection({
    getTicket,
    socketUrl: (ticket) => `ws://test/ws?ticket=${ticket}`,
    createSocket: (url) => new FakeSocket(url) as unknown as WebSocket,
    retryDelayMs: () => 1000,
    pingIntervalMs: 25_000,
  });
  return { connection, getTicket };
}

describe('tableConnection', () => {
  beforeEach(() => {
    FakeSocket.instances = [];
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('opens with a ticket, subscribes, and passes each table its own messages', async () => {
    const { connection } = setup();
    const one = vi.fn();
    const two = vi.fn();
    connection.watch(1, one);
    connection.watch(2, two);
    await vi.waitFor(() => expect(FakeSocket.instances).toHaveLength(1));
    const socket = FakeSocket.latest();
    expect(socket.url).toBe('ws://test/ws?ticket=ticket-1');
    expect(connection.status()).toBe('connecting');

    socket.open();
    expect(connection.status()).toBe('live');
    expect(socket.sent).toEqual([
      { type: 'subscribe', tableId: 1 },
      { type: 'subscribe', tableId: 2 },
    ]);

    socket.receive({ type: 'state', tableId: 2, state: {}, events: [] });
    expect(two).toHaveBeenCalledOnce();
    expect(one).not.toHaveBeenCalled();

    vi.advanceTimersByTime(25_000);
    expect(socket.sent.at(-1)).toEqual({ type: 'ping' });
  });

  it('reconnects with a new ticket after the connection drops and subscribes again', async () => {
    const { connection, getTicket } = setup();
    const statuses: string[] = [];
    connection.onStatus((s) => statuses.push(s));
    connection.watch(1, vi.fn());
    await vi.waitFor(() => expect(FakeSocket.instances).toHaveLength(1));
    FakeSocket.latest().open();

    FakeSocket.latest().drop();
    expect(connection.status()).toBe('reconnecting');
    await vi.advanceTimersByTimeAsync(1000);
    expect(getTicket).toHaveBeenCalledTimes(2);
    const second = FakeSocket.latest();
    expect(second.url).toContain('ticket-2');
    second.open();
    expect(second.sent).toEqual([{ type: 'subscribe', tableId: 1 }]);
    expect(statuses).toEqual(['connecting', 'live', 'reconnecting', 'live']);
  });

  it('keeps retrying when a ticket cannot be had', async () => {
    const { connection, getTicket } = setup();
    getTicket.mockRejectedValueOnce(new Error('offline'));
    connection.watch(1, vi.fn());
    await vi.advanceTimersByTimeAsync(0);
    expect(connection.status()).toBe('reconnecting');
    await vi.advanceTimersByTimeAsync(1000);
    expect(FakeSocket.instances).toHaveLength(1);
  });

  it('unsubscribes, and closes once nothing is watched', async () => {
    const { connection } = setup();
    const stopOne = connection.watch(1, vi.fn());
    const stopTwo = connection.watch(2, vi.fn());
    await vi.waitFor(() => expect(FakeSocket.instances).toHaveLength(1));
    const socket = FakeSocket.latest();
    socket.open();

    stopOne();
    expect(socket.sent.at(-1)).toEqual({ type: 'unsubscribe', tableId: 1 });
    expect(socket.readyState).toBe(1);
    stopTwo();
    expect(socket.readyState).toBe(3);
    expect(connection.status()).toBe('closed');

    // A late close event from the old socket doesn't start a reconnect.
    socket.drop();
    await vi.advanceTimersByTimeAsync(5000);
    expect(FakeSocket.instances).toHaveLength(1);
  });
});
