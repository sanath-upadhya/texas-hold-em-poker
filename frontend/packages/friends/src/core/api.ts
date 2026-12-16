import type { FoundPlayer, FriendsList } from './types.ts';

/**
 * Your app's JSON request function: sends `json` as the body, adds your sign-in, throws on an
 * error status (with the problem detail's message), resolves with the parsed body (or nothing).
 */
export type JsonFetch = <T>(path: string, init?: { method?: string; json?: unknown }) => Promise<T>;

/** friends-starter's REST API. Changes answer with the whole list, as `list` would. */
export interface FriendsApi {
  list(): Promise<FriendsList>;
  /** Players whose username starts with `q` (2+ letters), each with how they stand with you. */
  search(q: string): Promise<FoundPlayer[]>;
  /** Sends a friend request (if they had asked you, you become friends). */
  request(username: string): Promise<FriendsList>;
  accept(requestId: number): Promise<FriendsList>;
  decline(requestId: number): Promise<void>;
  /** Takes back a request you sent. */
  cancel(requestId: number): Promise<void>;
  remove(username: string): Promise<void>;
}

/** The friends API over your request function; `base` is where friends-starter serves it. */
export function createFriendsApi(fetchJson: JsonFetch, base = '/api/friends'): FriendsApi {
  return {
    list: () => fetchJson<FriendsList>(base),
    search: (q) => fetchJson<FoundPlayer[]>(`${base}/search?q=${encodeURIComponent(q)}`),
    request: (username) =>
      fetchJson<FriendsList>(`${base}/requests`, { method: 'POST', json: { username } }),
    accept: (requestId) =>
      fetchJson<FriendsList>(`${base}/requests/${requestId}/accept`, { method: 'POST' }),
    decline: (requestId) =>
      fetchJson<void>(`${base}/requests/${requestId}/decline`, { method: 'POST' }),
    cancel: (requestId) => fetchJson<void>(`${base}/requests/${requestId}`, { method: 'DELETE' }),
    remove: (username) =>
      fetchJson<void>(`${base}/${encodeURIComponent(username)}`, { method: 'DELETE' }),
  };
}
