# Architecture

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (Web MVC, WebSocket, Security as an OAuth2 resource server, Data JPA, Validation, Mail, Actuator), Maven wrapper |
| Database | PostgreSQL 16, schema owned by Flyway migrations; Hibernate only validates |
| Messaging between backends | Valkey 8 (open-source Redis) pub/sub through Lettuce; an in-process bus when there is only one backend |
| Secrets | OpenBao (open-source Vault), read through Spring Cloud Vault with an AppRole login |
| API docs | springdoc-openapi (Swagger UI and `/v3/api-docs`) |
| Bot model at run time | ONNX Runtime for Java |
| Frontend | React 19, TypeScript 7, Vite 8, Tailwind CSS 4, React Router, TanStack Query, Zustand, oxlint, Prettier, Vitest + Testing Library |
| Model training | Python 3.12, PyTorch (CPU), ONNX export, pytest, ruff |
| Web server | nginx in the frontend container: serves the app, forwards `/api` and `/ws`, round-robin over both backends |
| Logs | Grafana Alloy ships every container's output to Grafana Loki; Grafana dashboards |
| Email | Mailpit locally (captures all mail); a real SMTP provider in production |
| CI | GitHub Actions |

## The pieces

```mermaid
flowchart LR
    browser["Browser (React app)"]
    nginx["frontend: nginx"]
    b1["backend (NODE_ID backend-1)"]
    b2["backend-2 (NODE_ID backend-2)"]
    db[("Postgres")]
    vk[("Valkey")]
    bao["OpenBao"]
    mail["Mailpit / SMTP"]
    gh["GitHub Releases (bot model)"]
    browser -->|"HTTP /api, WebSocket /ws"| nginx
    nginx --> b1 & b2
    b1 & b2 --> db
    b1 & b2 <-->|"commands and table updates"| vk
    b1 & b2 -->|"secrets at startup"| bao
    b1 & b2 --> mail
    b1 & b2 -->|"newest bot-model-v*"| gh
```

Every backend is the same program and can answer any request. What differs is which **tables** each one runs.

### Modules

The repository is being split into reusable modules that another project could use unchanged
(Spring Boot starter jars and npm packages), one small step at a time, without changing how the game
behaves. The modules live here, next to the game, and are published from here by `libs-v*` tags
([Reusable libraries](libraries.md)):

- **Backend:** `backend/pom.xml` is a Maven parent that holds the shared versions (Spring Boot,
  Spring Cloud, springdoc, ONNX Runtime) and lists the modules. The game itself is the `app` module
  (`backend/app/`, artifact `holdem`, the jar the Docker image runs). Reusable modules get their own
  folder beside it and the app depends on them (groupId `io.github.sanath-upadhya`, the Maven
  Central namespace; the `release` profile adds what Central needs). `backend/holdem-engine/` is the first: the poker
  rules (`engine/`, `model/`) as plain Java with no dependencies. `backend/web-basics-starter/` is a
  Spring Boot starter (wires itself when it's on the classpath; settings under `web-basics.*`): a UTC
  `Clock` bean, problem-details errors for the common cases (validation, conflicts, 404, 429, the
  catch-all 500 with the request id), the request log with request ids, and `LogValues` masking. The
  game keeps its own exceptions in `web/ApiExceptionHandler`, which runs before the starter's.
  `backend/user-directory/` is the contract feature modules use to see accounts without touching the
  `users` table: `UserDirectory` (look up by username or ids, prefix search; the game implements it in
  `user/JdbcUserDirectory`) and `AccountDeletedEvent`, which account deletion publishes so each feature
  removes its own rows. Friends and chat go through it.
  `backend/module-migrations-starter/` lets each module keep its own Flyway migrations (own folder,
  numbering and history table), run right after the app's own ([Data model › Module migrations](data-model.md#module-migrations)).
  `backend/friends-starter/` is friends as a plug-in feature: requests, the friends list, search,
  limits and `/api/friends`, with its own `friendships` migration and accounts from `UserDirectory`.
  The game only supplies online status through the starter's `FriendPresence` (`friends/Presence`:
  last seen and which table a friend is at), since the tables also use last-seen times.
  `backend/auth-starter/` is sign-in: access tokens (signing, checking, the issuer), login by
  username or email with the failed-login limit, the password encoder, and a check on every signed-in
  request that the account still exists and isn't locked, with its roles read fresh, plus two-step
  sign-up and password reset with emailed codes (`SignUps`, `PasswordResets`, their tables as module
  migration `auth`), and a default `users` table for projects without accounts of their own. The game
  gives it accounts (`user/UserAuthAccounts`), its own code emails, the Terms and invite codes as
  sign-up details (`invites/InviteSignUpHook`), and keeps its own endpoints (`auth/AuthController`,
  answering with the full user).
  `backend/chat-starter/` is chat in named rooms: sending (cleaned, swear words masked, a slow-down
  limit), recent history, hourly clean-up of old messages and mutes, with its own `chat_messages`
  and `chat_mutes` migration and accounts from `UserDirectory`. The game's rooms are table ids:
  `chat/TableChat` keeps practice tables out, `chat/TableChatAccess` lets only players seated at an
  open table write, the table socket delivers the messages, and `chat/api/ChatController` keeps
  `/api/chat/mutes` with the game's avatar type (the starter's own is off, `chat.web: false`).
  `cd backend && ./mvnw test` builds and tests every module; tests run with the module's folder as
  the working directory, so paths like `../../training/fixtures` start from `backend/app`.
- **Frontend:** `frontend/` is still the app and is also the root of npm workspaces: packages live
  in `frontend/packages/<name>` (published as `@sanath-upadhya/<name>`), and `npm ci` in `frontend/`
  links them in. Each package keeps a React-free `core` entry for the planned mobile app and a
  `theme.css` for Tailwind 4. `@sanath-upadhya/ui` has the design tokens, base styles and shared
  components (buttons, fields, alerts, form controls, formatting); `@sanath-upadhya/playing-cards`
  has `PlayingCard`, its art, the chip icon and suit colours; `@sanath-upadhya/app-shell` is the page
  frame (header tabs with badges, profile link, footer), which the game fills with its own tabs and
  links in `src/app/AppHeader.tsx` and `SiteFooter.tsx`.
  `@sanath-upadhya/friends` has the friends screens over `friends-starter`'s API; the game plugs in
  its avatars, table words and Join through `FriendsProvider` (`src/features/friends/gameFriends.ts`).

  `@sanath-upadhya/auth` has the sign-in screens (sign in, sign-up with the emailed code, forgot
  password), the `RequireAuth`/`GuestOnly` guards and the session store. The game gives it its felt
  layout, the lobby as home, the Hold'em words and its endpoints (`src/features/auth/gameAuth.ts`,
  `src/core/auth/gameAuthApi.ts`, which maps the game's `registrationId`/`resetId`), and wraps two
  screens: `features/auth/LoginPage.tsx` (account-deleted and invite notices) and `RegisterPage.tsx`
  (inviter banner, invite code, Terms checkbox).

  `@sanath-upadhya/chat` has the chat screens (panel, phone sheet and strip, speech bubbles, mutes)
  and the chat state helpers; the game feeds it from the table socket (`src/core/table/chat.ts`:
  socket messages, joins and leaves as notices) and gives it the table words and quick messages
  (`src/features/chat/gameChat.ts`); the profile's Table chat card keeps its on/off switch around
  the package's `MutedPlayers`.

With chat, every planned module is split out; nothing is published until the first `libs-v*` tag.

### Backend packages (`com.poker.holdem`, in `backend/app/`)

| Package | Responsibility |
|---|---|
| `engine/` (module `holdem-engine`) | The poker rules as a pure function: `TableEngine` takes the table state and a command and returns the new state and events. No Spring, no database, no clock of its own, so it runs the same in tests, after a crash and in bot simulations. `HandEvaluator` ranks 7-card hands, `Pots` builds side pots |
| `model/` (module `holdem-engine`) | Card, deck and hand-rank types used by the engine |
| `table/` | Live tables: `TableActor` (one thread per table), `TableService` (buy-in, cash-out, open and recover tables), leases and claiming across servers, public and private table management |
| `table/api/` | `/api/tables` REST and the `/ws` WebSocket, which work on any backend and forward to the table's owner |
| `table/bus/` | `TableBus`: Valkey pub/sub, or in-process with one backend |
| `table/practice/`, `table/bots/`, `table/bots/tuning/`, `table/bots/model/` | Practice tables, bot policies, nightly tuning, the trained model (see [Bots](bots-and-training.md)) |
| `auth/`, `user/`, `friends/`, `chat/`, `history/`, `leaderboard/`, `analytics/`, `admin/` | One package per feature, each with its controller, service and DTOs |
| `persistence/` | JPA entities and Spring Data repositories |
| `config/`, `web/`, `logging/` | Security, the game's own error responses (the rest come from web-basics-starter), the game event log |

### How a table runs

The design is in the [game engine plan](game-engine-plan.md); this is what was built.

- **One owner per table.** A table runs in memory on exactly one backend, on one thread (`TableActor`), which applies commands to the engine one at a time. Who owns a table is a lease row in Postgres (`table_leases`) with an epoch number. The owner renews it every 3 s; a lease not renewed for 10 s can be taken by another backend. Every write the owner makes checks its epoch, so a backend that lost a table can never write to it again.
- **Any backend is a gateway.** A player's browser connects to whichever backend nginx picks. That backend's `TableGateway` sends the player's commands to the owner over the bus and receives the owner's updates, already cut per player (each player only ever receives their own hole cards).
- **Crash recovery.** Every command of the running hand is written to `table_commands` before anyone sees its result. If a backend dies, another takes over the lease after about 10 s and replays the hand from those rows, so the hand carries on. When a hand ends it is written to the history tables and its command rows are deleted in the same transaction.
- **Sharing the work.** `TableClaimer` on every backend claims free tables up to its fair share (`server_nodes` heartbeats say how many backends are running), then up to `MAX_TABLES`. Every 30 s a backend more than 10% over the average hands its quietest tables (at most 5) to the others, each once its hand ends. On a graceful stop it hands all of its tables off, waiting up to `SHUTDOWN_WAIT` for running hands.
- **Jobs that run once.** Some jobs must run on a single backend: managing the public tables (`TableManager`) and nightly bot tuning (`NightlyTuning`). These hold a row in `cluster_roles`; if that backend stops, another takes the role over.
- **Practice tables** are the exception: they run in memory on the backend that opened them, with no lease and no command log (`practice_tables` only records which backend has it).

### A player's action, end to end

1. The app asks for a one-time socket ticket (`POST /api/tables/socket-ticket`, valid 30 s) and opens `/ws?ticket=…`.
2. It sends `{"type":"subscribe","tableId":7}`; the gateway checks the player may see the table (private tables: members only) and sends the full state for that player plus the latest chat.
3. The player raises: `{"type":"act","tableId":7,"commandId":"…","action":"RAISE","amount":40}`. The gateway forwards it to the owner (on the bus when the owner is another backend).
4. The owner's actor applies it to the engine, writes the command to `table_commands`, and publishes the change per player. Every gateway with watchers of table 7 pushes `{"type":"state", …}` to them.
5. The action clock, time bank, bots and the next hand are all timers inside the same actor, so everything about one table happens in order on one thread.

## Frontend

```
frontend/src/
  core/       no React: API client and generated types, auth store, validation, live table logic
              (WebSocket connection with reconnect, state reducer, bet sizing, seat layout, chat lines)
  ui/         app-only components: avatars, logo, social icons (shared ones are in frontend/packages/)
  features/   one folder per screen: auth, lobby, table, practice, private, history, leaderboard,
              profile, friends, chat, topup, rules, legal, analytics, admin
  app/        routes, guards (RequireAuth with the Terms gate, RequireStaff, RequireAdmin), layout, header and footer
```

- `core/` stays free of React so the planned mobile app (Capacitor, wrapping the same app) can reuse it unchanged.
- Server data goes through TanStack Query; the session (token and expiry) is a small Zustand store kept in `localStorage`.
- API types are generated from the backend's OpenAPI document (`npm run gen:api`), so a renamed field breaks the type check instead of the app.

### Screens

| Path | Screen |
|---|---|
| `/login`, `/register`, `/register/verify`, `/forgot-password`, `/forgot-password/reset` | Sign-in, two-step registration, password reset |
| `/lobby` | Public tables by stake level with the Normal/Turbo switch, Play, private tables and invitations, friend requests, chip top-up |
| `/tables/:tableId` | The table (also practice mode), with chat, the action clock and showdown choices |
| `/practice` | Set up a practice table: number of bots, difficulty, style, speed |
| `/private/new`, `/join/:code` | Open a private table; join one from an invite link |
| `/history`, `/history/hands/:handId` | Hand history and replay |
| `/leaderboard` | Weekly, monthly and all-time rankings |
| `/profile` | Avatar, password, friends, table chat settings, appear offline, Help (guided tours), delete account, staff tools |
| `/analytics` | Site numbers (Analytics and Admin roles) |
| `/admin`, `/admin/users/:username` | Players, Bots, Deploy and Activity log tabs (Admin role) |
| `/rules`, `/terms`, `/privacy` | How to play; Terms and Conditions; Privacy policy (public; text in `features/legal/`, shared facts in `core/legal/legal.ts`) |

### Design

- Mobile first: every screen is built for a phone and widened for larger screens. Touch targets are at least 44 px, and every control is a real button or labelled field.
- Colours, the table felt and surfaces are design tokens in `frontend/packages/ui/theme.css` and `src/index.css` (`bg-surface`, `text-muted`, `bg-accent`, the felt colours); components use the tokens, not raw colours.
- Some screens show less on phones: the Analytics tab is in the header from `sm` up and the Admin tab from `lg` up; on smaller screens both are reached from the profile's Staff tools card. Table chat is a side panel on `lg` and a strip with a bottom sheet on phones.
- Guided tours (`core/tour/`: steps, card placement and the running-tour store; `features/tour/TourOverlay`, mounted in the signed-in layout) point at elements by their `data-tour` name and leave out steps whose element isn't on the page. Step text uses live values. Tours: lobby, table (`/tables/:id`, mounted in `TablePage`, paused while it's the player's turn on the clock), practice, profile, history, leaderboard. A step waits briefly for its element while the page loads. The ? button is in the header from `sm` up on pages with a tour and on every table header; phones use the profile's Help card.
- Charts on the Analytics page are hand-drawn SVG, with no chart library.
- New screens start from a mockup reviewed before building; the visual reference is the "Hold'em UI Mockup" design canvas.
