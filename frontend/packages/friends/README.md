# @sanath-upadhya/friends

Friends for React apps on Tailwind 4, TanStack Query and React Router, talking to the
`friends-starter` Spring Boot module (`/api/friends`): the friends card (add by username, requests
to accept or decline, your friends with online status, requests you sent), a lobby card of friends
online, a one-line notice when requests are waiting, and avatars with an online dot. Your avatar
art, the words for what friends are doing and an action per friend (such as Join) come in through
`FriendsProvider`. It uses the design tokens and buttons of `@sanath-upadhya/ui`.

```bash
npm install @sanath-upadhya/friends @sanath-upadhya/ui
```

```css
/* src/index.css, after Tailwind */
@import '@sanath-upadhya/ui/theme.css';
@import '@sanath-upadhya/friends/theme.css';
```

```tsx
import {
  FriendsProvider,
  FriendsSection,
  FriendsOnline,
  FriendRequestsNotice,
  createFriendsApi,
} from '@sanath-upadhya/friends';

// Your JSON request function: adds the sign-in, throws on an error status.
const friendsApi = createFriendsApi(myApiClient);

<QueryClientProvider client={queryClient}>
  <FriendsProvider
    config={{
      api: friendsApi,
      Avatar: ({ avatar, username, className }) => (
        <MyAvatar id={avatar} name={username} className={className} />
      ),
      describeActivity: (a) => (a.kind === 'MEETING' ? `In ${a.placeName}` : 'Busy'), // optional
      FriendAction: ({ friend }) => null, // optional, e.g. a Join link
      friendsPath: '/profile#friends', // where the notices link to
    }}
  >
    <FriendRequestsNotice />
    <FriendsOnline />
    <FriendsSection tour="profile-friends" />
  </FriendsProvider>
</QueryClientProvider>;
```

`useFriends()` is the shared, polling query (key `FRIENDS_QUERY_KEY`) for things like a dot on the
header avatar. `/core` has the types, the API client and the presence helpers without React.
