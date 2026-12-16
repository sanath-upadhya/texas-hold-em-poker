import { createContext, useContext, type ComponentType } from 'react';
import type { ChatMutesApi } from './core/api.ts';

/** Props the app's avatar component gets: the avatar key, the name (for initials) and a size class. */
export interface ChatAvatarProps {
  avatar: string | null | undefined;
  username: string;
  /** The avatar's size (e.g. `size-8`) plus any extra classes. */
  className?: string;
}

/** Everything the chat screens say that depends on where the chat is (a table, a match, a group). */
export interface ChatWords {
  /** The panel's title and the strip's label, e.g. "Table chat". */
  title: string;
  /** The message box's placeholder and label. */
  placeholder: string;
  /** No messages yet, for someone who can write. */
  empty: string;
  /** Under the messages for someone who can only read. */
  readOnly: string;
  /** Under "Mute <name>" in a name's menu. */
  muteHint: string;
  /** At the top of the muted players view. */
  mutedIntro: string;
  /** The heading of the people here, in the muted players view. */
  here: string;
  /** Nobody else is here. */
  nobodyHere: string;
  /** Under the muted players list in the profile card. */
  mutedNote: string;
  /** The profile card when you muted nobody. */
  noneMuted: string;
}

export const DEFAULT_WORDS: ChatWords = {
  title: 'Chat',
  placeholder: 'Write a message',
  empty: 'No messages yet. Say hello.',
  readOnly: "You can read this chat but can't write here.",
  muteHint: 'Hides their messages for you everywhere. Undo in your profile.',
  mutedIntro: "Muted players' messages are hidden for you everywhere. They aren't told.",
  here: 'Here now',
  nobodyHere: 'Nobody else is here.',
  mutedNote: "Their messages are hidden for you everywhere. They aren't told.",
  noneMuted: "You haven't muted anyone. Tap a name in a chat to mute them.",
};

/** What the chat screens need from the app. */
export interface ChatConfig {
  /** chat-starter's mutes API (`createChatMutesApi`). */
  api: ChatMutesApi;
  /** Draws a player's avatar (decorative: the screens label the controls around it). */
  Avatar: ComponentType<ChatAvatarProps>;
  /** Your words for the chat (any left out keep the defaults). */
  words?: Partial<ChatWords>;
  /** One-tap messages over the message box (default: none). */
  quickMessages?: string[];
  /** Where the full muted list is (the profile card), linked from the muted view (default `/profile#chat`). */
  mutesPath?: string;
}

export interface ResolvedConfig {
  api: ChatMutesApi;
  Avatar: ComponentType<ChatAvatarProps>;
  words: ChatWords;
  quickMessages: string[];
  mutesPath: string;
}

export const ChatContext = createContext<ResolvedConfig | null>(null);

export function useChatConfig(): ResolvedConfig {
  const config = useContext(ChatContext);
  if (!config) throw new Error('Chat screens must be inside <ChatProvider>');
  return config;
}
