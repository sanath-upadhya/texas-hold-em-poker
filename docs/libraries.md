# Reusable libraries

Some pieces of the game are published for other projects to use unchanged. They are public, so a
project needs no token to add them.

| Library | Where | What |
|---|---|---|
| `com.sanathupadhya:holdem-engine` | Maven Central | Texas Hold'em rules as plain Java, no dependencies: cards, the hand evaluator, `TableEngine` (commands in, events out, deterministic), side pots |
| `com.sanathupadhya:web-basics-starter` | Maven Central | Spring Boot starter: RFC 9457 problem-details errors, a request log with request ids, `LogValues` masking, a UTC `Clock` bean |
| `com.sanathupadhya:user-directory` | Maven Central | The contract feature modules use to see accounts: `UserDirectory` (your app implements it over its own users) and `AccountDeletedEvent` (publish it when an account is deleted; modules remove their rows). Plain Java |
| `com.sanathupadhya:friends-starter` | Maven Central | Spring Boot starter: friend requests by username, friends list, search, limits, a REST API at `/api/friends` and its own table; accounts from your `UserDirectory`, online status from an optional `FriendPresence` |
| `com.sanathupadhya:auth-starter` | Maven Central | Spring Boot starter: sign-in with signed access tokens (JWT), login by username or email with a failed-login limit (in memory or Valkey), tokens of deleted or locked accounts refused on every request, roles read fresh each time; accounts from your `AuthAccounts` |
| `com.sanathupadhya:chat-starter` | Maven Central | Spring Boot starter: chat in rooms you name (a table, a match, a group), swear-word masking, a slow-down limit, recent history, old messages deleted, and mutes with a REST API at `/api/chat/mutes`; its own tables; who may write is yours to decide (`ChatRoomAccess`) |
| `com.sanathupadhya:module-migrations-starter` | Maven Central | Spring Boot starter: each feature module keeps its own Flyway migrations (own folder, numbering and history table), run right after your app's own; a baseline setting for databases that already have a module's tables |
| `@sanath-upadhya/ui` | npmjs.com | React UI kit for Tailwind 4: design tokens and base styles, `Button`, `TextField`, `CodeInput`, `Alert`, form controls, `useNow`, number/date formatting |
| `@sanath-upadhya/playing-cards` | npmjs.com | `PlayingCard` (codes like `As`), court-card art, `ChipIcon`, suit colours, card names |
| `@sanath-upadhya/friends` | npmjs.com | The friends screens for `friends-starter`: friends card (add by username, requests, online status), friends online, requests notice; your avatar and words through `FriendsProvider` |
| `@sanath-upadhya/app-shell` | npmjs.com | Page frame for React Router: header tabs (per screen size) with count badges, profile link, footer with social and page links; your logo, tabs and links as props |
| `@sanath-upadhya/chat` | npmjs.com | The chat screens for `chat-starter`: chat panel and phone sheet with quick messages, a strip with unread count, speech bubbles, muting from a name, a muted players card with search; chat state helpers in `core`; your avatar and words through `ChatProvider` |

They are licensed MIT (each module folder has its `LICENSE`). They live in this repository next to
the game (`backend/<module>/`, `frontend/packages/<name>/`, see [Architecture › Modules](architecture.md#modules)),
and the game uses them from source, so a change shows up in the game at once and in other projects
with the next release.

## Using them in a new project

Requirements: Java 21 and Spring Boot 4.1 for the jars; React 19 and Tailwind 4 for the packages.

### Backend

```xml
<dependency>
    <groupId>com.sanathupadhya</groupId>
    <artifactId>web-basics-starter</artifactId>
    <version>1.0.0</version>
</dependency>
<dependency>
    <groupId>com.sanathupadhya</groupId>
    <artifactId>holdem-engine</artifactId>
    <version>1.0.0</version>
</dependency>
```

The starter wires itself. Its settings (all optional):

```yaml
web-basics:
  request-log:
    enabled: true            # one log line per request, with a request id
    logger-name: requests    # the logger those lines go to
    skip-paths: [/actuator/health]
    security-chain: false    # true = you add the RequestLoggingFilter bean to your Spring Security chain yourself
```

A `RequestUserResolver` bean names the user in each log line (without one it logs `-`). Throw
`InvalidFieldException`, `ConflictException` or `TooManyRequestsException` for 400, 409 and 429
answers, and `NotAllowedException` for a 409 without a field (a limit, a state). The starter's
error handler has the lowest precedence: give your own `@RestControllerAdvice` an `@Order` to handle
your exceptions first.

#### Friends

Add `friends-starter` (it brings `user-directory`, `web-basics-starter` and
`module-migrations-starter`) and give it your accounts as a `UserDirectory` bean. It creates its
`friendships` table on start (its own Flyway history, `flyway_friends_history`) and serves
`/api/friends` (list, search, requests, accept, decline, cancel, remove). Secure that path like the
rest of your API: the starter takes the signed-in user's id from the principal's name, so with a JWT
the `sub` claim must be the user id (a UUID). Publish an `AccountDeletedEvent` when an account goes
and its rows go with it.

```yaml
friends:
  max-friends: 200
  max-waiting-requests: 50
  poll-interval: 30s   # sent to the frontend as pollSeconds
  web: true            # false = no REST API, use the Friends bean yourself
```

Online status is optional: a `FriendPresence` bean answers who is online, when they were last seen
and what they are doing (`FriendActivity(kind, placeId, placeName)`, kinds are yours to name).
Without one, friends show offline. `Friends.befriendInvited` makes two players friends at once, for
invite links. The screens are `@sanath-upadhya/friends` (its README shows the setup).

#### Sign-in

Add `auth-starter` (it brings `web-basics-starter`, `user-directory`, `module-migrations-starter`,
Spring Security and the OAuth2 resource server). With a database and no accounts of your own, it
brings its own: a `users` table (id, username, email, password hash, `role` (authority
`ROLE_<role>`, default `USER`), avatar, locked/deleted times; module migration `auth-accounts`) and
`JdbcAccounts`, which is the `AuthAccounts`, the `AccountRegistry` and the `UserDirectory` the other
starters need. To use your own accounts instead, give it an `AuthAccounts` bean: `findByLogin` (username or email, ignoring case;
id, username, password hash, locked) and `authoritiesIfActive` (called on every signed-in request
with the token's subject: the account's roles, or empty if it was deleted or locked, which answers
401). It serves `POST /api/auth/login` (`{"login", "password"}` → `accessToken`, `tokenType`,
`expiresIn` in seconds, `user` = `{id, username}`), signs tokens with your secret (subject = the
account id, so friends and the other starters see it as the principal's name) and adds a
`PasswordEncoder` (BCrypt, stored as `{bcrypt}...`). Wire it into your security chain:

```java
@Bean
SecurityFilterChain api(HttpSecurity http, AccountJwtConverter accounts) throws Exception {
    return http.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                    .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                    .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(accounts)))
            .build();
}
```

```yaml
auth:
  jwt-secret: ${JWT_SECRET}   # required, at least 32 bytes: openssl rand -base64 32
  issuer: app                 # the tokens' iss claim; others are refused
  token-ttl: 4h
  locked-message: This account is locked.
  web: true                   # false = no login endpoint; call LoginService yourself
  login-limit:
    enabled: true
    account-failures: 10      # per account (or name typed) ...
    ip-failures: 30           # ... or per address, within the window: then 429 until it ends
    window: 15m
    valkey-url: ""            # e.g. redis://valkey:6379 to share counts between servers (add lettuce-core)
```

Wrong passwords, unknown names and passwords over 72 bytes all answer the same 401; a locked
account with the right password gets 403 with your `locked-message`. Every attempt publishes a
`LoginAttemptEvent` (account id, `LoginOutcome`, address) for metrics or anything else you do on
sign-in. To answer login with your own user details, set `auth.web: false` and call
`LoginService.login(login, password, ip)` from your controller (the game does this).

#### Sign-up and password reset

Also in `auth-starter`, on when there is a database (`JdbcClient`), an `AccountRegistry` (the
default accounts above, or yours: `ensureAvailable`, `create(NewAccount)`, `findById`,
`changePassword`) and a way to send the codes. It keeps waiting sign-ups and resets in its own
tables (`pending_registrations`, `password_resets`; module migration `auth`) and serves:

| `POST /api/auth/...` | Body → answer |
|---|---|
| `register` | `username`, `email`, `password` → 202 `id`, masked `email`, `expiresInSeconds`, `resendInSeconds`; a 6-digit code is emailed |
| `register/verify` | `registrationId`, `code` → 201 token (as login); wrong code 400 `attemptsRemaining`, expired 410 |
| `register/resend` | `registrationId` → 202, a new code |
| `password-reset` | `email` → 202 (the same answer for unknown addresses, which get no email) |
| `password-reset/confirm` | `resetId`, `code`, `newPassword` → 200 token; a locked account gets 403 |
| `password-reset/resend` | `resetId` → 202 |

Add these paths to `permitAll` in your security chain. Codes are stored hashed and work once; one
address gets one email a minute and five an hour (429 + `retryAfterSeconds`); five wrong codes throw
the sign-up away; a taken username or email is 409 with `field`; an email that couldn't be sent is
503 and nothing is kept. Emails go through Spring's `JavaMailSender` (`spring.mail.*`) with plain
text naming `auth.mail.app-name`; for your own wording, declare a `VerificationEmailSender` bean.

```yaml
auth:
  mail:
    from: "My App <no-reply@example.com>"   # required for the built-in sender
    app-name: My App
  codes:
    code-ttl: 10m
    max-attempts: 5
    resend-cooldown: 60s
    max-sends-per-hour: 5
    keep-expired-for: 1h    # then the scheduled clean-up deletes them (with @EnableScheduling)
```

Extra sign-up fields (an invite code, a Terms version) go in through `SignUps.start(username,
email, password, details)`: `details` is a string map kept with the sign-up and handed back to
`AccountRegistry.create` and to `SignUpHook` beans (`check` before the email goes, `created` in the
account's transaction). For that, set `auth.web: false` and call `SignUps` and `PasswordResets`
from your own controller (the game does this, to add the Terms and invite codes and answer with its
full user). Publish an `AccountDeletedEvent` when an account goes and its resets go with it.

#### Chat

Add `chat-starter` (it brings `user-directory`, `web-basics-starter` and
`module-migrations-starter`) and give it your accounts as a `UserDirectory` bean. It creates its
`chat_messages` and `chat_mutes` tables on start (history `flyway_chat_history`). A room is any
key you choose, up to 64 characters (the game uses each table's id). `Chat.send(room, userId,
text)` cleans the text, masks swear words, refuses empty or too long messages
(`IllegalArgumentException`) and a player writing too fast (`NotAllowedException`), and returns the
message with the sender's name and avatar; `Chat.recent(room)` gives the latest ones, oldest first,
deleted accounts as "Deleted player". Delivering messages live is yours (WebSocket, SSE, polling).
A `ChatRoomAccess` bean decides who may write in a room (throw to refuse); without one, every
signed-in account may.

Mutes (`ChatMutes`) are a list per player of whose messages they don't want to see; hiding them is
up to your frontend, so the muted player isn't told. The REST API (`GET /api/chat/mutes`,
`/search?q=`, `PUT`/`DELETE /{username}`) takes the user id from the principal's name like
`friends-starter`. Publish an `AccountDeletedEvent` when an account goes and its mutes go with it.
Old messages are deleted every hour (with `@EnableScheduling`).

```yaml
chat:
  max-length: 200        # characters per message (at most 500)
  burst-messages: 5      # a player sends at most this many ...
  burst-window: 10s      # ... in this window (counted per server)
  history-size: 50       # Chat.recent returns at most this many ...
  history-window: 2h     # ... from this far back
  retention: 7d          # then they're deleted
  max-mutes: 500
  web: true              # false = no mutes REST API, use the ChatMutes bean yourself
```

### Frontend

```bash
npm install @sanath-upadhya/ui @sanath-upadhya/playing-cards @sanath-upadhya/app-shell
```

```css
/* src/index.css */
@import 'tailwindcss';
@import '@sanath-upadhya/ui/theme.css';
@import '@sanath-upadhya/playing-cards/theme.css';
@import '@sanath-upadhya/app-shell/theme.css';
```

```tsx
import { Button, formatChips } from '@sanath-upadhya/ui';
import { PlayingCard } from '@sanath-upadhya/playing-cards';
import { ShellFrame, ShellHeader, ShellFooter } from '@sanath-upadhya/app-shell';
```

Each theme tells Tailwind to scan its package for class names, so nothing else needs setting up.
Override any token (`--color-accent`, ...) in your own `@theme` block. `/core` entries
(`@sanath-upadhya/ui/core`, `@sanath-upadhya/playing-cards/core`) have the helpers without React.

The screens over the starters: `@sanath-upadhya/friends` (friends card, friends online, requests
notice) and `@sanath-upadhya/auth` (sign in, sign-up with the emailed code, forgot password, the
`RequireAuth`/`GuestOnly` guards and a session store) and `@sanath-upadhya/chat` (chat panel, phone
sheet and strip, speech bubbles, muting and a muted players card; you deliver the messages and keep
them with its `core` helpers). Each package's README shows its setup: for
auth, an `AuthProvider` with `createAuthApi(yourFetch)`, `createAuthStore(browserTokenStorage(...))`,
your layout and words; extra sign-up fields go in through `RegisterPage`'s props.

## Releasing

All libraries share one version, set by the tag (the versions in the repository, `0.1.0-SNAPSHOT`
and `0.1.0`, are placeholders and never published). Use semantic versions: 1.0.1 for a fix, 1.1.0
for something new, 2.0.0 for a breaking change. A version can be published only once.

1. Merge the change to `master`.
2. Tag a `master` commit `libs-vX.Y.Z` and push it:
   ```bash
   git tag -a libs-v1.0.0 -m "Libraries 1.0.0" && git push origin libs-v1.0.0
   ```
3. The **Publish libraries** workflow (`.github/workflows/publish-libs.yml`) runs the modules' tests,
   then publishes the jars to Maven Central (it waits until Central has validated and published
   them; they can take up to an hour more to show in searches) and the packages to npmjs.com.

`libs-v*` tags never build the game's images, and the game's `v*` tags never publish libraries. If
one half fails, fix it and use "Run workflow" with the tag and only the registry that failed.

CI checks on every pull request that the jars (with sources and javadoc) and the packages' `dist/`
still build.

## One-time setup

### Maven Central

1. Sign in at [central.sonatype.com](https://central.sonatype.com) with GitHub.
2. Namespaces › Add namespace `com.sanathupadhya` (the reverse of the domain `sanathupadhya.com`,
   which proves the name is yours). Central shows a verification key: add a DNS **TXT** record on
   the domain's root (`@`) with that key as its value (Cloudflare › sanathupadhya.com › DNS ›
   Add record), wait a few minutes, then press Verify. The record can be deleted once the namespace
   shows as verified.
3. Make a signing key and publish its public half:
   ```bash
   gpg --quick-gen-key "Sanath Upadhya" ed25519 sign 5y
   gpg --keyserver keyserver.ubuntu.com --send-keys <KEY ID>
   gpg --armor --export-secret-keys <KEY ID>   # the value of MAVEN_GPG_PRIVATE_KEY
   ```
   Keep an offline copy of the key; releases must keep using it (or a new key, published the same way).
4. Account › Generate user token. Add repository secrets (Settings › Secrets and variables ›
   Actions): `CENTRAL_TOKEN_USERNAME` and `CENTRAL_TOKEN_PASSWORD` (the token's two parts),
   `MAVEN_GPG_PRIVATE_KEY` (the armored key) and `MAVEN_GPG_PASSPHRASE`.

### npmjs.com

1. Create the npm account `sanath-upadhya` with two-factor sign-in; it owns the `@sanath-upadhya` scope.
2. Publish each package once by hand, because trusted publishing can only be set up for a package
   that exists. From a clean checkout of `master` (Node isn't needed on the computer):
   ```bash
   docker run --rm -it -v "$PWD/frontend":/app -w /app node:26.13.1-alpine sh -c \
     "npm ci && npm login && npm publish -w packages/ui && npm publish -w packages/playing-cards && npm publish -w packages/app-shell && npm publish -w packages/friends && npm publish -w packages/auth && npm publish -w packages/chat"
   ```
   That publishes the placeholder `0.1.0`; the first tag (`libs-v1.0.0`) follows it.
3. On npmjs.com, each package › Settings › Trusted publishing › GitHub Actions: user
   `sanath-upadhya`, repository `texas-hold-em-poker`, workflow `publish-libs.yml`. Then, under
   Publishing access, choose to require two-factor sign-in and disallow tokens.

No npm token is stored anywhere: the workflow proves who it is to npm with GitHub's OpenID Connect,
and npm attaches provenance (which commit and workflow built it) to every release.

## How the packages are built

The game and its tests read the packages' TypeScript source: their `exports` have a
`@sanath-upadhya/source` condition that points at `src/`, which `vite.config.ts` and
`tsconfig.app.json` ask for. Everyone else gets the default condition, `dist/` (JavaScript plus
type declarations), which `npm run build` in a package makes with `tsconfig.build.json`; `npm pack`
and `npm publish` run it first. Relative imports inside a package name the file with its extension
(`./Button.tsx`), and the build rewrites them to `.js`, so the output also works in Node (tests).

The Maven `release` profile (`backend/pom.xml`) adds sources and javadoc jars, signs everything with
GPG and uploads one bundle with the Central publishing plugin; the `app` module is never published.
