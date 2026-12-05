# CLAUDE.md

Texas Hold'em poker as a website: Java/Spring Boot API + React SPA, played with play chips.
A mobile app (Capacitor wrapping the same SPA) is planned, so keep `frontend/src/core/` free of React.

## Layout

| Path | What |
|---|---|
| `backend/` | Spring Boot 4.1, Java 21, Maven (use `./mvnw`). Package `com.poker.holdem` |
| `backend/.../model/` | Game POJOs (Card, Deck, HandRank, EvaluatedHand; the older mutable Player/Table/Hand/Pot are unused) |
| `backend/.../engine/` | Pure rules, no Spring: `HandEvaluator`, `TableEngine` (commands in, events out, deterministic), `Pots` |
| `backend/.../table/` | Live tables: `TableActor` (one thread per table, action clock + time bank, bots, hand log), `TableService` (buy-in/cash-out, open/recover tables), `JpaTablePersistence`. Several servers share tables via `TableLeases` (`table_leases`, epoch fencing on every write; `server_nodes` heartbeats) and `TableClaimer` (renew every 3 s, claim free tables up to the fair share then `app.cluster.max-tables`; every 30 s rebalance by handing the quietest tables off after their hand ends; on graceful shutdown hand every table off, `TableService.handOff`/`TableActor.drain`). `NODE_ID` must be unique per running backend. `TableManager` (one server at a time, `cluster_roles`): public tables per stake level from `app.public-tables.levels` (`poker_tables.stake_level`) and clock speed from `app.public-tables.speeds` (Normal 30 s + 45 s bank, Turbo 15 s + 20 s; `poker_tables.speed`, the table's own `action_timeout_ms`/`time_bank_ms`, NULL = `app.tables`; counted per level and speed); opens another table when every table at a level has at most one free seat, closes extra tables empty for 10 min; closed tables stop where they run and refuse buy-ins. `PublicTables`: the lobby's speeds (`GET /api/tables/speeds`), levels (`GET /api/tables/levels`) and Play (`POST /api/tables/levels/{id}/play?speed=turbo`, `api/PlayDealer`: deals you in at the table you sit at, else a free seat at the busiest running table with room, else a new one, buying in with the level's max buy-in or the whole balance if less). `table/bus/`: `TableBus` (Valkey pub/sub when `VALKEY_URL` is set, else in-process): requests to a table's owner, every change published already cut per player, socket tickets |
| `backend/.../table/` (private) | Private tables (`PrivateTables`, REST `/api/private-tables`, `app.private-tables`): a host opens one (blinds of a public level, 2–9 seats, Normal/Turbo/Relaxed) and shares `/join/{inviteCode}`; joining adds a `private_table_members` row, and only members see it (`GET /api/tables`, `/api/tables/{id}`, `/ws`; others get 404, via `TableAccess` in `TableGateway`). Real chips; hands show in history (`privateTable`) but not on the leaderboard. One open per host; a new code revokes the old link. Closes after 30 min empty (`TableManager`) or by the host (`close_requested_at`; `TableClaimer` → `TableService.closeAfterHand`: hand ends, everyone cashed out, `CLOSED`). Invites by username (`PrivateTableInvites`, `private_table_invites`): host only, search `/{id}/players?q=`, the host's friends with their table status `/{id}/friends` (the invite dialog's one search box: friends first, then other players), invite/cancel `/{id}/invites`; the invitee lists `/invitations` (with `pollSeconds` = `app.private-tables.invite-poll-interval`) and accepts (becomes a member) or declines; unanswered invites lapse after `invite-expiry` (24 h), at most `max-waiting-invites` (20) per table; JOINED = in `private_table_members` |
| `backend/.../table/practice/` | Practice tables (`PracticeTables`): one player against 1–8 bots, in memory on the server that opened it, with free practice chips (100 big blinds, free rebuy; `app.practice`). No lease, hand log, history or chip balance (`TablePersistence.none()`). Each bot has a `BotDifficulty` (Easy = `SimpleBotPolicy`, plain hand-strength rules; Medium and Hard = `table/bots/SmartBotPolicy` with a `Skill`: Monte Carlo equity (`Equity`, fast `HandScore`) against pot odds, Hard also reads ranges, position, initiative, traps, bet sizes) and a style 0 (cautious) to 100 (aggressive); a broke bot is replaced after the hand. `BotStrengthSimulationTest` plays duplicate bot-vs-bot matches on the real engine and checks Hard > Medium > Easy: rerun it after tuning a bot. `PracticeRoutes` (`practice_tables`) says which server runs it; its API id is minus the row id. Speeds: the public ones plus Relaxed (no clock, action timeout 0). Closes on End, a new practice table, or 10 min idle. REST `/api/practice` (`options`, start, current, end, `rebuy`); play goes through `/api/tables/{id}` and `/ws` like any table, for its player only |
| `backend/.../table/api/` | `/api/tables` REST and the `/ws` WebSocket, on any server: `TableGateway` sends to the owner (`TableHost` answers and publishes changes) (one-time ticket from `POST /api/tables/socket-ticket`; pushes a full per-player `TableStateResponse` + visible events on every change) |
| `backend/.../history/` | Hand history API for the hands a user played (`GET /api/hands?before=&size=`, `/api/hands/stats`, `/api/hands/{id}`, 404 if they weren't dealt in). Other players' hole cards and hand names only if `hand_players.cards_shown`; deleted accounts named "Deleted player". Blinds, antes and returned bets are `hand_actions` rows (`HandActionType`), `street_total` = the "raise to" amount |
| `backend/.../leaderboard/` | `GET /api/leaderboard?period=` `week` (default), `month` or `all`: top 50 by net chips won in public-table hands (`hand_players.net_result`; ties: more hands won, then name) plus your own line (`you`, null if no hands). Weeks start Monday 00:00 UTC, months on the 1st. Each period's ranking is cached for a minute per server. Deleted accounts stay ranked as "Deleted player" |
| `backend/.../admin/` | Roles (`persistence/entity/Role`, `users.role`: `PLAYER` < `ANALYTICS` < `ADMIN`, each has the ones below). `config/AccountAuthenticationConverter` reads the role from the DB on every request (no role in the JWT; changes apply at once) and refuses deleted accounts. `SecurityConfig`: `/api/analytics/**` needs ANALYTICS, `/api/admin/**` ADMIN. Admin API: `GET /api/admin/staff`, `PUT /api/admin/users/{username or email}/role` (not your own). `scripts/set-role.sh <username or email> <role>` from the CLI (how the first admin is made). `UserEntity` is `@DynamicUpdate` so a stale save can't undo a role change. Never commit real accounts or emails |
| `backend/.../analytics/` | `GET /api/analytics/summary?days=7\|30\|90&tz=<IANA zone>` (Analytics/Admin): registered, sign-ups, active players (dealt into a hand), hands played, per day in the viewer's zone (SQL `AT TIME ZONE`; bare offsets refused, Postgres reads them backwards); cached 5 min per range+zone, `playingNow`/`tablesInPlay` (`table_seats` at open tables) live |
| `backend/.../friends/` | Friends (`Friends`, REST `/api/friends`, `app.friends`): `friendships` table, one row per pair either way (`PENDING`/`ACCEPTED`). Send by username (`/requests`; asking someone who asked you makes you friends), accept/decline (`/requests/{id}/accept`, `/decline`), cancel (`DELETE /requests/{id}`), remove (`DELETE /{username}`); decline, cancel and remove delete the row silently. `GET /api/friends` = friends, received, sent, `pollSeconds`; `/search?q=` (2+ letters) with each player's `relation`. Limits `max-friends` (200), `max-waiting-requests` (50); rows deleted with the account. Online status (`Presence`): `config/LastSeenFilter` writes `users.last_seen_at` on signed-in requests at most once per `last-seen-interval` (1 min); a friend is `online` if seen within `online-window` (2 min) or `playing` (a seat at an open table, sitting in or seen recently, or a practice table on a live server; private tables are never named). On `GET /api/friends` and the invite dialog's friends. "Appear offline" (`users.appear_offline_since`, `PUT /api/users/me/appear-offline`, switch at the top of the profile's Friends card): friends see you offline with "Last seen" stopped at when you turned it on; you still see them |
| `backend/.../persistence/` | JPA entities + Spring Data repositories |
| `backend/.../logging/` | Request log + request id (`RequestLoggingFilter`), `LogValues` (masking), `GameEventLog` (for the game engine to call) |
| `backend/.../auth/` | Login, JWT, two-step registration (`auth/registration/`: emailed 6-digit code), forgot password (`auth/reset/`: same emailed code and limits; unknown addresses get the same answer and no email) |
| `backend/.../user/` | The logged-in user's profile (`/api/users/me`, avatar, password change, account deletion: the row is kept but anonymised with `deleted_at` set, and `config/AccountAuthenticationConverter` refuses its tokens). Free chip top-ups (`user/topup/`, `GET`/`POST /api/users/me/top-up`, `app.top-up`): under 1,000 chips in all (balance + `table_seats` stacks) tops back up to 10,000, once per 24 h from the last one (`users.last_top_up_at`, `TOP_UP` chip transaction). Preset avatars: `persistence/entity/Avatar` enum; artwork in `frontend/src/ui/avatars.tsx` |
| `backend/src/main/resources/db/migration/` | Flyway migrations (`V1__…`, `V2__…`). Hibernate only validates (`ddl-auto: validate`) |
| `frontend/` | React 19, TypeScript 7, Vite 8, Tailwind 4, React Router, TanStack Query, Zustand, oxlint |
| `frontend/src/core/` | No React: API client, generated API types, auth store, validation, live tables (`core/table/`: WebSocket connection with reconnect, state reducer, bet sizes, seat layout) |
| `frontend/src/ui/`, `features/`, `app/` | Shared components, screens (auth, lobby, practice setup at `/practice`, leaderboard at `/leaderboard`, Analytics at `/analytics` for Analytics/Admin roles (`RequireStaff` guard, tab on `sm`+ only, phones reach it from the profile's Staff tools card; charts are hand-drawn SVG in `features/analytics/DailyChart.tsx`), rules, profile (with the Friends card, `features/friends/`: `useFriends` polls `/api/friends` for the lobby notice and the dot on the header avatar), table at `/tables/:id`, which has a practice mode when `state.practice`), routing/guards/layout |
| `infra/openbao/` | Secrets server config, policy, and `init.sh` (generates secrets on first run) |
| `infra/loki/`, `infra/alloy/`, `infra/grafana/` | Centralised logs: Alloy ships every container's output to Loki; Grafana (provisioned data source + "Hold'em logs" dashboard) |
| `docs/` | Design docs: `game-engine-plan.md` (engine, tables across servers, milestones) |
| `docker-compose.yml` | openbao, openbao-init, db (Postgres 16), valkey, mailpit, backend + backend-2 (NODE_ID backend-1/2), frontend (nginx, round-robin over both backends), loki, alloy, grafana |

## Running

```bash
docker compose up --build -d   # app http://localhost:3000, API :8080 (backend-2 :8081), emails http://localhost:8025, OpenBao UI :8200, Grafana :3001
docker compose down            # stop, keep data
docker compose down -v         # wipe ALL data; OpenBao and Postgres volumes must always be wiped together
```

- Registering needs the 6-digit code from the email: read it in Mailpit (UI or `GET :8025/api/v1/search?query=to:<email>`).
- Swagger UI: http://localhost:8080/swagger-ui.html
- Logs: Grafana http://localhost:3001 (admin; password `docker compose exec grafana cat /run/secrets/grafana/admin-password`). `./scripts/check-logs.sh [username]` verifies all services reach Loki.

## Testing and checks

- Backend: `cd backend && ./mvnw test`. Repository/API tests use Testcontainers (real Postgres) and are **skipped** if Docker isn't running. API tests extend `support/ApiTestBase` (MockMvc, rolled-back transaction, `RecordingEmailSender` captures codes, `MutableClock` to move time).
- Frontend: Node is **not installed** on this Mac. Run tooling in Docker from the repo root:
  ```bash
  docker run --rm -v "$PWD/frontend":/app -v holdem-fe-node-modules:/app/node_modules -w /app \
    node:26.13.1-alpine sh -c "npm ci && npm run format:check && npm run lint && npm run typecheck && npm test && npm run build"
  ```
  Tests are Vitest + Testing Library; `src/test/helpers.tsx` has `renderApp(path, session)` (real routes, mocked `fetch`).
- Real-browser checks: Playwright in `mcr.microsoft.com/playwright:v1.65.2-noble` against `http://host.docker.internal:3000` (add `--add-host=host.docker.internal:host-gateway`). This has caught bugs unit tests missed (proxy 403s, layout).
- After changing backend API DTOs/endpoints: start the stack, then regenerate frontend types and commit them:
  `docker run --rm -v "$PWD/frontend":/app -v holdem-fe-node-modules:/app/node_modules -w /app --add-host=host.docker.internal:host-gateway -e API_DOCS_URL=http://host.docker.internal:8080/v3/api-docs node:26.13.1-alpine npm run gen:api`

## Conventions

- Chips are `long`/`BIGINT`. Cards are 2-char codes (`As`, `Td`): `Card.code()` / `PlayingCard code="As"`.
- Errors are RFC 9457 problem details from `web/ApiExceptionHandler`; field errors under `errors`, extra fields like `attemptsRemaining`, `retryAfterSeconds`. Frontend reads them via `ApiError` (`fieldErrors`, `numberField()`).
- Response DTOs are named `*Response`; `OpenApiConfig` marks their fields required so generated TS types aren't optional.
- New public endpoints must be added to `permitAll` in `config/SecurityConfig`; everything else requires the JWT (`Authorization: Bearer`).
- Secrets (JWT key, DB password) live in OpenBao at `secret/holdem`, loaded via Spring Cloud Vault (AppRole). Never put secrets in the repo or `.env` files. Tests set their own JWT secret.
- Logging: SLF4J, one line per event as `Thing happened: key=value ...`. Never log passwords, codes or tokens; mask emails with `LogValues`. Logs go to stdout (shipped to Loki by Alloy; keep the Spring Boot line format, Alloy parses the level and request id from it) and, in Docker, `/var/log/holdem/holdem.log` on the `backend-logs` volume (README "Logs").
- Use the injected `Clock` bean (not `Instant.now()`) for any time-based rule, so tests can control time.
- nginx (frontend container) forwards `/api` with `Host $http_host`; the backend trusts forwarded headers. Keep both, or browser POSTs get 403 (CORS).
- Frontend: mobile-first, touch targets ≥ 44px, real labels/buttons, design tokens in `src/index.css` (`bg-surface`, `text-muted`, `bg-accent`, felt colors). Visual reference: the "Hold'em UI Mockup" design canvas.

## Workflow (the user's preference)

1. For larger features, propose a plan in chat and wait for answers before building. Small, clear asks can be built directly.
2. Branch from an up-to-date `master`, one new branch per PR named after the work: `feature/<short-description>` (or `fix/`, `docs/`, `chore/`). Push there, not to a session's auto-generated `claude/…` branch, and never reuse a branch for a later PR. Never commit to `master`.
3. Build, run all checks (backend, frontend, and the stack in Docker/Playwright when UI or infra changes), commit locally.
4. **Push only when the user says so** (they usually want `docker compose down` first). Pushing auto-opens a PR (`.github/workflows/auto-pr.yml`).
5. Wait for CI and report the PR link and job results. The user reviews and merges on GitHub; never merge.

CI (`.github/workflows/ci.yml`) runs path-filtered `backend`, `frontend`, `docker-stack` jobs (the stack job registers a user end to end via Mailpit) plus `ci-ok`, the **only required check** on `master`.
