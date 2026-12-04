import { vi } from 'vitest';

/** A WebSocket stand-in: tests open it, push server messages and read what the app sent. */
export class FakeSocket {
  static instances: FakeSocket[] = [];
  static readonly OPEN = 1;
  readyState = 0;
  sent: unknown[] = [];
  onopen: (() => void) | null = null;
  onmessage: ((e: { data: string }) => void) | null = null;
  onclose: (() => void) | null = null;

  url: string;

  constructor(url: string) {
    this.url = url;
    FakeSocket.instances.push(this);
  }

  send(data: string) {
    this.sent.push(JSON.parse(data));
  }

  close() {
    this.readyState = 3;
  }

  /** The server accepted the connection. */
  open() {
    this.readyState = 1;
    this.onopen?.();
  }

  /** The server sent a message. */
  receive(message: unknown) {
    this.onmessage?.({ data: JSON.stringify(message) });
  }

  /** The connection dropped. */
  drop() {
    this.readyState = 3;
    this.onclose?.();
  }

  static latest(): FakeSocket {
    const socket = FakeSocket.instances.at(-1);
    if (!socket) throw new Error('No socket was opened');
    return socket;
  }

  /** Replaces the global WebSocket for this test. */
  static install() {
    FakeSocket.instances = [];
    vi.stubGlobal('WebSocket', FakeSocket);
  }
}
