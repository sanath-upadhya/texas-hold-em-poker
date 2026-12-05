import type { ClientMessage, ServerMessage } from './messages';

export type ConnectionStatus = 'connecting' | 'live' | 'reconnecting' | 'closed';

export interface TableConnectionOptions {
  /** A fresh one-time ticket for `/ws` (POST /api/tables/socket-ticket). */
  getTicket: () => Promise<string>;
  /** The socket URL for a ticket. */
  socketUrl: (ticket: string) => string;
  /** Defaults to the global WebSocket (tests pass a fake). */
  createSocket?: (url: string) => WebSocket;
  /** Wait before reconnect attempt n (from 0). */
  retryDelayMs?: (attempt: number) => number;
  pingIntervalMs?: number;
}

/** WebSocket.OPEN (not read from the global, which tests may replace). */
const OPEN = 1;

type Listener = (message: ServerMessage) => void;
type StatusListener = (status: ConnectionStatus) => void;

/** 0.5 s, 1 s, 2 s, 4 s, then every 8 s. */
const defaultRetryDelay = (attempt: number) => Math.min(8000, 500 * 2 ** attempt);

/**
 * One WebSocket for every table this app watches. Opens when the first table is watched and
 * closes after the last stops; reconnects (with a new ticket) when the connection drops, then
 * subscribes again, and the server answers each subscribe with the full current state.
 */
export function createTableConnection({
  getTicket,
  socketUrl,
  createSocket = (url) => new WebSocket(url),
  retryDelayMs = defaultRetryDelay,
  pingIntervalMs = 25_000,
}: TableConnectionOptions) {
  const listeners = new Map<number, Set<Listener>>();
  const statusListeners = new Set<StatusListener>();
  let socket: WebSocket | null = null;
  let status: ConnectionStatus = 'closed';
  let attempt = 0;
  let retryTimer: ReturnType<typeof setTimeout> | undefined;
  let pingTimer: ReturnType<typeof setInterval> | undefined;
  /** Bumped on every open/close so callbacks from an old socket do nothing. */
  let generation = 0;

  function setStatus(next: ConnectionStatus) {
    if (status === next) return;
    status = next;
    statusListeners.forEach((l) => l(next));
  }

  function send(message: ClientMessage) {
    if (socket?.readyState === OPEN) socket.send(JSON.stringify(message));
  }

  function dispatch(message: ServerMessage) {
    if (message.type === 'pong') return;
    const tableId = message.tableId;
    if (tableId === undefined || tableId < 0) {
      listeners.forEach((set) => set.forEach((l) => l(message)));
    } else {
      listeners.get(tableId)?.forEach((l) => l(message));
    }
  }

  async function open() {
    const mine = ++generation;
    setStatus(attempt === 0 ? 'connecting' : 'reconnecting');
    let ticket: string;
    try {
      ticket = await getTicket();
    } catch {
      if (mine === generation) scheduleRetry();
      return;
    }
    if (mine !== generation) return;
    const ws = createSocket(socketUrl(ticket));
    socket = ws;
    ws.onopen = () => {
      if (mine !== generation) return;
      attempt = 0;
      setStatus('live');
      listeners.forEach((_, tableId) => send({ type: 'subscribe', tableId }));
      clearInterval(pingTimer);
      pingTimer = setInterval(() => send({ type: 'ping' }), pingIntervalMs);
    };
    ws.onmessage = (e: MessageEvent) => {
      if (mine !== generation) return;
      let message: ServerMessage;
      try {
        message = JSON.parse(String(e.data)) as ServerMessage;
      } catch {
        return;
      }
      dispatch(message);
    };
    ws.onclose = () => {
      if (mine !== generation) return;
      socket = null;
      clearInterval(pingTimer);
      scheduleRetry();
    };
  }

  function scheduleRetry() {
    if (listeners.size === 0) {
      setStatus('closed');
      return;
    }
    setStatus('reconnecting');
    clearTimeout(retryTimer);
    retryTimer = setTimeout(() => void open(), retryDelayMs(attempt++));
  }

  function close() {
    generation++;
    clearTimeout(retryTimer);
    clearInterval(pingTimer);
    const ws = socket;
    socket = null;
    attempt = 0;
    ws?.close();
    setStatus('closed');
  }

  return {
    /** Starts updates for a table; returns a function that stops them. */
    watch(tableId: number, listener: Listener): () => void {
      let set = listeners.get(tableId);
      if (!set) {
        set = new Set();
        listeners.set(tableId, set);
        send({ type: 'subscribe', tableId });
      }
      set.add(listener);
      if (!socket && status === 'closed') void open();
      return () => {
        const current = listeners.get(tableId);
        if (!current?.delete(listener) || current.size > 0) return;
        listeners.delete(tableId);
        send({ type: 'unsubscribe', tableId });
        if (listeners.size === 0) close();
      };
    },
    /** Sends a message if the socket is open; false if it isn't (nothing is queued). */
    send(message: ClientMessage): boolean {
      if (socket?.readyState !== OPEN) return false;
      socket.send(JSON.stringify(message));
      return true;
    },
    status: () => status,
    onStatus(listener: StatusListener): () => void {
      statusListeners.add(listener);
      return () => statusListeners.delete(listener);
    },
    /** Closes now and stops reconnecting (on sign-out). */
    close() {
      listeners.clear();
      close();
    },
  };
}

export type TableConnection = ReturnType<typeof createTableConnection>;

/** `ws://` or `wss://` on this page's host; nginx and the Vite dev server forward `/ws`. */
export function sameOriginSocketUrl(ticket: string): string {
  const { protocol, host } = window.location;
  return `${protocol === 'https:' ? 'wss' : 'ws'}://${host}/ws?ticket=${encodeURIComponent(ticket)}`;
}
