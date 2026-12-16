# @sanath-upadhya/chat

Chat screens for React apps on Tailwind 4, TanStack Query and React Router, for the `chat-starter`
Spring Boot module: a chat panel (side panel on large screens, a sheet on phones) with quick
messages, a one-line strip with the latest message and an unread count, speech bubbles, muting a
player from their name or from the "Muted players" view, and a muted players card with search for
a profile page (`/api/chat/mutes`). Messages reach you however your app delivers them (WebSocket,
SSE, polling): the `core` entry keeps the chat state. Your avatar art and words come in through
`ChatProvider`. It uses the design tokens and `Alert` of `@sanath-upadhya/ui`.

```bash
npm install @sanath-upadhya/chat @sanath-upadhya/ui
```

```css
/* src/index.css, after Tailwind */
@import '@sanath-upadhya/ui/theme.css';
@import '@sanath-upadhya/chat/theme.css';
```

```tsx
import {
  ChatPanel,
  ChatProvider,
  MutedPlayers,
  createChatMutesApi,
  emptyChat,
  useChatMutes,
  withHistory,
  withMessage,
} from '@sanath-upadhya/chat';

// Your JSON request function: adds the sign-in, throws on an error status.
const mutesApi = createChatMutesApi(myApiClient);

<QueryClientProvider client={queryClient}>
  <ChatProvider
    config={{
      api: mutesApi,
      Avatar: ({ avatar, username, className }) => (
        <MyAvatar id={avatar} name={username} className={className} />
      ),
      words: { title: 'Room chat', placeholder: 'Message the room' }, // any of ChatWords
      quickMessages: ['Hi', 'Thanks'], // optional one-tap messages
      mutesPath: '/settings#chat', // where MutedPlayers is, linked from the muted view
    }}
  >
    <Room />
  </ChatProvider>
</QueryClientProvider>;

function Room() {
  const [chat, setChat] = useState(emptyChat);
  const mutes = useChatMutes();
  // On your socket's messages:
  //   setChat((c) => withHistory(c, recentMessages, maxLength));
  //   setChat((c) => withMessage(c, message, Date.now()));
  return (
    <ChatPanel
      lines={chat.lines}
      me={me.username}
      canChat
      maxLength={chat.maxLength}
      players={othersHere} // [{ name, avatar }] for the muted view
      mutes={mutes}
      onSend={(text) => socket.send(text)} // false if offline
      error={lastRefusal}
    />
  );
}
```

`ChatSheet` (phones) takes the same props plus `onClose`; `ChatStrip` opens it; `SpeechBubble`
shows `bubbles(chat, mutes.names, now)` over a player. `withNotices(chat, [notice('Ann joined',
Date.now())])` adds grey lines. `/core` has the types, the mutes API client and the chat state
helpers without React.
