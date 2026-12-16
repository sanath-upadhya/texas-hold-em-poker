/** One message as chat-starter returns it. `avatar` is null for a deleted account ("Deleted player"). */
export interface ChatMessage {
  id: number;
  username: string;
  /** Your app's avatar key. */
  avatar: string | null;
  text: string;
  sentAt: string;
}

/** A player you muted, and since when (`GET /api/chat/mutes`). */
export interface MutedPlayer {
  username: string;
  avatar: string | null;
  mutedAt: string;
}

/** A player found by username, with whether you muted them (`/api/chat/mutes/search`). */
export interface MuteSearchResult {
  username: string;
  avatar: string | null;
  muted: boolean;
}

/** A line in the chat: something a player wrote, or a grey notice from your app (joins, leaves). */
export type ChatLine =
  | {
      kind: 'message';
      id: number;
      username: string;
      avatar: string | null;
      text: string;
      sentAt: string;
      /** When it arrived here (ms), for live messages; history has none (no speech bubble). */
      receivedAt: number | null;
    }
  | { kind: 'notice'; id: string; text: string; at: number };

export interface ChatState {
  lines: ChatLine[];
  /** The longest message the server takes; null until you know it. */
  maxLength: number | null;
}
