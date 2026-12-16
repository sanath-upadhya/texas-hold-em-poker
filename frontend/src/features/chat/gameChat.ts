import type { ChatConfig, ChatMutesApi } from '@sanath-upadhya/chat';
import { FriendAvatar } from '../friends/FriendPresence';

/** How the chat package (`@sanath-upadhya/chat`) fits the game: table words and quick messages. */
export function gameChatConfig(api: ChatMutesApi): ChatConfig {
  return {
    api,
    Avatar: FriendAvatar,
    words: {
      title: 'Table chat',
      placeholder: 'Message the table',
      empty: 'No messages yet. Say hello to the table.',
      readOnly: "You're watching. Take a seat to chat.",
      muteHint: 'Hides their messages for you at every table. Undo in your profile.',
      mutedIntro:
        "Muted players' messages and bubbles are hidden for you at every table. They aren't told.",
      here: 'At this table',
      nobodyHere: 'Nobody else is seated.',
      mutedNote: "Their messages and bubbles are hidden for you at every table. They aren't told.",
      noneMuted: "You haven't muted anyone. Tap a name in a table's chat to mute them.",
    },
    quickMessages: ['Nice hand', 'Good luck', 'Thanks', 'gg'],
    mutesPath: '/profile#table-chat',
  };
}
