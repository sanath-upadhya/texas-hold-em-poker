import type { MuteSearchResult, MutedPlayer } from './types.ts';

/**
 * Your app's JSON request function: sends `json` as the body, adds your sign-in, throws on an
 * error status (with the problem detail's message), resolves with the parsed body.
 */
export type JsonFetch = <T>(path: string, init?: { method?: string; json?: unknown }) => Promise<T>;

/** chat-starter's mutes API. Mute and unmute answer with the whole muted list. */
export interface ChatMutesApi {
  /** The players you muted, most recent first. */
  list(): Promise<MutedPlayer[]>;
  /** Players whose username starts with `q` (2+ letters), each with whether you muted them. */
  search(q: string): Promise<MuteSearchResult[]>;
  mute(username: string): Promise<MutedPlayer[]>;
  unmute(username: string): Promise<MutedPlayer[]>;
}

/** The mutes API over your request function; `base` is where chat-starter serves it. */
export function createChatMutesApi(fetchJson: JsonFetch, base = '/api/chat/mutes'): ChatMutesApi {
  const one = (username: string) => `${base}/${encodeURIComponent(username)}`;
  return {
    list: () => fetchJson<MutedPlayer[]>(base),
    search: (q) => fetchJson<MuteSearchResult[]>(`${base}/search?q=${encodeURIComponent(q)}`),
    mute: (username) => fetchJson<MutedPlayer[]>(one(username), { method: 'PUT' }),
    unmute: (username) => fetchJson<MutedPlayer[]>(one(username), { method: 'DELETE' }),
  };
}
