# Texas Hold'em Poker

A Texas Hold'em poker game, played in the browser.

**Documentation:** start at [docs/README.md](docs/README.md) for getting started, architecture, features and rules, the API, the data model, the bots and their trained model, security, operations, contributing and the roadmap.

## Repository layout

| Folder      | Contents |
|-------------|----------|
| `backend/`  | REST API and game logic: Java 21, Spring Boot, PostgreSQL (Maven project) |
| `frontend/` | Web UI: React, TypeScript, Vite, Tailwind CSS (see `frontend/README.md`) |
| `training/` | The bots' trained model: Python, PyTorch, ONNX (see `training/README.md`) |

Other folders: `infra/` (OpenBao secrets server, Loki, Alloy and Grafana setup), `scripts/` (developer helpers), `docs/` ([project documentation](docs/README.md), including the [game engine plan](docs/game-engine-plan.md)).

## Running locally

Requirements: Docker. To run the backend outside Docker as well: JDK 21+.

### Everything in containers

```bash
docker compose up --build -d     # OpenBao, Postgres, Valkey, two backends, frontend, Mailpit, Loki/Alloy/Grafana; app on http://localhost:3000
docker compose down              # stop (data is kept)
docker compose down -v           # stop and delete all data, including secrets
```

Verification emails are not delivered anywhere locally: [Mailpit](https://mailpit.axllent.org) catches them. Read them (and the registration codes) at **http://localhost:8025**.

All logs are searchable in Grafana at **http://localhost:3001** (see [Logs](#logs)).

### Backend from your IDE or terminal

```bash
docker compose up -d db                     # Postgres + OpenBao only
eval "$(./scripts/backend-dev-env.sh)"      # OpenBao login for this shell (nothing written to disk)
cd backend && ./mvnw -pl app spring-boot:run
```

### Frontend dev server

```bash
cd frontend && npm ci && npm run dev        # http://localhost:5173, /api goes to the backend on :8080
```

No Node on your machine? Run the same commands in Docker:
`docker run --rm -it -p 5173:5173 -v "$PWD/frontend":/app -v holdem-fe-node-modules:/app/node_modules -w /app -e API_PROXY_TARGET=http://host.docker.internal:8080 node:26.13.1-alpine sh -c "npm ci && npm run dev -- --host"`

### Tests

Backend: `./mvnw test` from `backend/`. They don't need OpenBao.
Frontend: `npm test` from `frontend/`. Database tests use Testcontainers and are skipped if Docker isn't running.

## Logs

The backend logs sign-ups, logins (including failed ones), every API request and every error. Passwords and verification codes are never logged, and email addresses are masked (`a***@example.com`).

```text
2026-12-03T16:34:25.878Z  INFO 1 --- [holdem] [http-nio-8080-exec-10] [3f9c2a1b] com.poker.holdem.auth.AuthService        : Login failed: user=alice reason=wrong-password
2026-12-03T16:34:25.894Z  INFO 1 --- [holdem] [http-nio-8080-exec-10] [3f9c2a1b] holdem.requests                          : POST /api/auth/login 401 103ms user=- ip=172.18.0.1
```

The `[3f9c2a1b]` part is the request id. Every line written while handling one request has the same id, and the API returns it in the `X-Request-Id` header (and as `requestId` in a 500 response), so `grep 3f9c2a1b` finds everything about one request.

| What | Logger | Examples |
|---|---|---|
| Requests | `holdem.requests` | `GET /api/users/me 200 7ms user=alice ip=…` (health checks are skipped) |
| Sign-ups | `i.g.s.auth.signup.SignUps`, `i.g.s.auth.reset.PasswordResets`, `c.p.h.auth.AuthService` | started, code resent, wrong code, expired, limits hit, account created, password reset |
| Logins | `c.p.h.auth.AuthService` | `Login: user=alice`, `Login failed: … reason=unknown-user / wrong-password` |
| Profile | `c.p.h.user.UserService` | `Avatar changed: user=alice from=FOX to=OWL` |
| Errors | `i.g.s.webbasics.ProblemDetailsAdvice`, `i.g.s.auth.AuthProblemsAdvice` | stack trace of any unexpected 500 (the first), failed verification emails (the second) |
| Games | `holdem.game` | table opened/closed, player seated/left, hand started/finished (ready for the game engine) |

### Grafana and Loki (all logs in one place)

Every container's output (backend, frontend/nginx, Postgres, OpenBao, Mailpit, and the logging tools themselves) is shipped to [Grafana Loki](https://grafana.com/oss/loki/) by [Grafana Alloy](https://grafana.com/oss/alloy/), and searched in [Grafana](https://grafana.com/oss/grafana/). All three are open source (Loki and Grafana AGPL-3.0, Alloy Apache-2.0), free, and run as part of `docker compose up`. The app itself doesn't change: Alloy reads container output through the Docker socket (mounted read-only).

- Open **http://localhost:3001** and log in as `admin`. The password is generated on first start and kept in OpenBao (`secret/grafana`):
  `docker compose exec grafana cat /run/secrets/grafana/admin-password`
- The home page is the **Hold'em overview** dashboard (metrics: see [Operations › Metrics](docs/operations.md#metrics)). The **Hold'em logs** dashboard has log volume per service, backend warnings and errors, sign-ups and logins, and all logs with a service filter and text search.
- For your own queries use **Explore** (LogQL). Labels: `service` (Compose service), `container`, `stream`, and `level` on backend lines. The backend's request id is searchable as `request_id`:
  ```text
  {service=~"backend.*", level="ERROR"}    # both backends (services backend and backend-2)
  {service="backend"} |= "Login failed"
  {service="backend"} | request_id="3f9c2a1b"
  {service="frontend"} |= "POST /api/auth/login"
  ```
- Loki keeps 14 days of logs on the `loki-data` volume, so they survive `docker compose down`. `docker compose down -v` deletes them.
- `./scripts/check-logs.sh [username]` checks that every service's logs are in Loki (and, with a username, that user's sign-up and login). CI runs it after registering a user. Set `GRAFANA_PASSWORD` to also check Grafana's data source and dashboard.

### Reading logs without Grafana

```bash
docker compose logs -f backend                                  # live output (also: Docker Desktop > Containers > backend > Logs)
docker compose logs -f frontend                                 # nginx: every page and API request
docker compose exec backend tail -f /var/log/holdem/holdem.log  # the log file
docker compose cp backend:/var/log/holdem ./logs                # copy all log files to ./logs on your machine
```

- `docker compose logs` keeps up to 5 × 10 MB per container and disappears when the container is removed (`docker compose down`).
- The log file is on the `backend-logs` volume, so it survives `down`, restarts and rebuilds. It rotates daily and at 10 MB (older files are gzipped as `holdem.log.YYYY-MM-DD.N.gz`), keeping 14 days and at most 200 MB. `docker compose down -v` deletes it with the rest of the data.
- `docker compose cp` needs the container to exist (running or stopped, not after `down`).
- Running the backend outside Docker logs to the console only. Set `LOG_FILE=/some/path/holdem.log` to get the file as well.
- Make a logger quieter or louder with an environment variable, e.g. `LOGGING_LEVEL_HOLDEM_REQUESTS=WARN` or `LOGGING_LEVEL_COM_POKER_HOLDEM=DEBUG`.

## Secrets

Secrets are kept in [OpenBao](https://openbao.org), an open-source secrets manager, never in the repository or in `.env` files.

- On the first `docker compose up`, `infra/openbao/init.sh` initialises OpenBao and generates random values for the JWT signing key and the database password, stored at `secret/holdem`.
- The backend logs in to OpenBao with an AppRole credential that can only **read** `secret/holdem`. Spring Cloud Vault loads the values as Spring properties at startup.
- Postgres receives its password as a file on a Docker volume.
- Every `docker compose up` issues the backend a new credential and revokes the old one.
- No root token is kept: the first start sets OpenBao up with it and revokes it. Later starts log in with a limited `holdem-init` AppRole. The unseal key and that login are in the `openbao-bootstrap` Docker volume locally, and in a root-only host folder in production ([Operations › OpenBao keys](docs/operations.md#openbao-keys)).
- OpenBao's web UI is at http://localhost:8200. Sign in (method Token) with a 10-minute token from `./scripts/openbao-token.sh`.
- Deleting the OpenBao and Postgres volumes must happen together (`docker compose down -v`); otherwise the regenerated database password won't match the existing database.

### Configuration

Backend settings, normally provided by `docker-compose.yml` or `scripts/backend-dev-env.sh`:

| Environment variable   | Default                                        | Purpose |
|------------------------|------------------------------------------------|---------|
| `VAULT_ENABLED`        | `false`                                        | Load secrets from OpenBao |
| `VAULT_URI`            | `http://localhost:8200`                        | OpenBao address |
| `VAULT_ROLE_ID` / `VAULT_SECRET_ID` | none                              | OpenBao AppRole login (or files in `VAULT_CREDENTIALS_DIR`) |
| `DB_URL`               | `jdbc:postgresql://localhost:5432/holdem`      | Database connection |
| `DB_USERNAME`          | `holdem`                                       | |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173`  | Browser origins allowed to call the API |
| `JWT_SECRET`, `DB_PASSWORD` | none / `holdem`                           | Only when running without OpenBao. Values from OpenBao take precedence |
| `NODE_ID`              | host name + random suffix                      | This backend's name among the servers sharing the tables; unique per running backend |
| `VALKEY_URL`           | none (single server)                           | Valkey connecting the backends, e.g. `redis://valkey:6379` |
| `MAX_TABLES`           | `100`                                          | Most tables this backend runs at once |
| `SHUTDOWN_WAIT`        | `25s`                                          | On a graceful stop, how long running hands get to finish before their tables move |

**Public tables.** The lobby's tables are managed by the server, per stake level (`app.public-tables.levels` in `application.yml`: blinds, buy-ins, seats, min and max tables). One backend at a time is the table manager: it keeps each level's minimum open, opens another table at a level once every table there has at most one free seat, and closes extra tables that have been empty for 10 minutes. If that backend stops, another takes the role over. The lobby lists the tables by stake level (`GET /api/tables/levels`); **Play** (`POST /api/tables/levels/{id}/play`) deals you in: it picks the table you already sit at, else the busiest table with a free seat, else opens one, and sits you at a free seat buying in with the level's maximum (or your whole balance if that is less). Each table card has **Join** (open the table and pick your own seat and buy-in) or, when it is full, **Watch**.

**Clock speeds.** Every level has tables at each speed in `app.public-tables.speeds`: Normal (30 s per decision, 45 s time bank) and Turbo (15 s, 20 s). The lobby has a Normal / Turbo switch (remembered on the device) that filters the tables and sets the speed Play uses (`?speed=turbo`); `GET /api/tables/speeds` lists them. A table copies its speed's clock when it opens, so changing the config only affects new tables.

**Tables across backends.** Each table runs on one backend at a time (a lease in Postgres). Every backend takes up to its fair share of the tables (spread evenly over the running backends), and every 30 s a backend running more than 10% over the average hands its quietest tables to the others, at most 5 at a time, each once its current hand has ended. On `docker compose stop` a backend does the same for all of its tables, waiting up to `SHUTDOWN_WAIT` for running hands; a backend that dies loses its tables to the others after about 10 s, and the running hand carries on from its log.

## Roles

Every account has a role (`users.role`). Every role plays poker; each also has what the ones before it have.

| Role | Can also |
|---|---|
| `PLAYER` | Nothing more (every new account) |
| `ANALYTICS` | See the Analytics tab and `/api/analytics/**` |
| `ADMIN` | Everything Analytics can, plus `/api/admin/**` (give roles) |

The server reads the role from the database on every request, so a change applies on the person's next click without logging out. Others get `403` on those paths.

Give a role in either of two ways: with `scripts/set-role.sh` (below), or as an admin through the API (`PUT /api/admin/users/{username or email}/role` with `{"role": "ANALYTICS"}`; `GET /api/admin/staff` lists everyone above Player; Swagger UI works). Admins can't change their own role through the API, so the last admin can't be removed by accident.

### Giving roles from the command line: `scripts/set-role.sh`

Until there is an admin console, this is how the first admin is made, and it works any time you have access to the machine running the stack.

```bash
./scripts/set-role.sh <username or email> admin|analytics|player
```

- **Where to run it:** from the repository root, on the machine where `docker compose up` is running. It runs one SQL `UPDATE` inside the `db` (Postgres) container through `docker compose exec`, so it needs Docker and the running stack, and nothing else (no password, no token).
- **Who it finds:** a live account whose username or email matches, ignoring case. Deleted accounts are never changed.
- **Roles:** `admin`, `analytics` or `player` (upper case works too). `player` takes a staff role away.
- **When it applies:** the server allows it on the person's next request, with no need to log out. The Analytics tab appears once the app reloads their profile (switching back to the window, or a refresh).
- **What it prints:** `<username>: <old role> -> <new role>`, and exits `0`. With no matching live account it prints `No live account with username or email '<value>'.` and exits `1`; a wrong role or missing argument prints the usage and exits `2`.
- **Safe with odd input:** the name is passed to Postgres as a quoted variable, so it can't change the SQL.

Examples:

```bash
./scripts/set-role.sh you@example.com admin      # make yourself the first admin (once per fresh database)
./scripts/set-role.sh priya_k analytics          # give someone the Analytics tab
./scripts/set-role.sh priya_k player             # take it away again
```

```text
priya_k: PLAYER -> ANALYTICS
```

After `docker compose down -v` the database is new, so run it again to make yourself admin. Keep real accounts and email addresses out of the repository (commands, docs and tests): run the script with your own details on your machine only.

### `GET /api/analytics/summary?days=30&tz=Europe/London`

Analytics and Admin only. Site-wide numbers for the last `days` days (7, 30 or 90; default 30, today included), with days cut in `tz` (a named IANA zone; default `UTC`): `registered` (every account so far, deleted ones too), `signUps`, `activePlayers` (dealt into at least one public or private hand), `handsPlayed`, plus `daily` (one entry per day, oldest first, with `signUps`, `activePlayers`, `handsPlayed`). Practice hands are never saved and bots aren't accounts, so neither counts. These are worked out at most every 5 minutes (`updatedAt`); `playingNow` and `tablesInPlay` (players seated at open tables) are always live. `400` with `errors.days` or `errors.tz` for other values.

## API

Browsable API docs: http://localhost:8080/swagger-ui.html (machine-readable: `/v3/api-docs`, from which the frontend generates its types).

Errors use [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details (`detail`, `status`, and for validation errors an `errors` object keyed by field).

### Registration (two steps, with email verification)

**1. `POST /api/auth/register`** emails a 6-digit code. No account exists yet.

```json
{ "username": "alice", "email": "alice@example.com", "password": "correct-horse" }
```

- `username`: 3–32 letters, digits or `_`; unique ignoring case
- `email`: valid email; unique ignoring case
- `password`: 8–72 characters (at most 72 bytes)

`202 Accepted`:

```json
{ "registrationId": "…", "email": "a•••@example.com", "expiresInSeconds": 600, "resendInSeconds": 60 }
```

Errors: `400` invalid fields, `409` username or email already registered, `429` too many codes
requested (`retryAfterSeconds`), `503` the email could not be sent. Registering again with the
same email replaces the previous code.

**2. `POST /api/auth/register/verify`** with `{ "registrationId": "…", "code": "482913" }` creates
the account (50,000 play chips and a random avatar) and logs in: `201 Created`:

```json
{
  "accessToken": "eyJhbGciOi...",
  "tokenType": "Bearer",
  "expiresIn": 14400,
  "user": {
    "id": "…", "username": "alice", "email": "alice@example.com", "chipBalance": 50000,
    "avatar": "FOX", "createdAt": "2026-12-03T16:34:25.894Z"
  }
}
```

Errors: `400` wrong code (`attemptsRemaining`; after 5 wrong codes the registration is discarded),
`410` code expired (codes last 10 minutes), `404` registration no longer exists, `409` the username
or email was taken meanwhile.

**`POST /api/auth/register/resend`** with `{ "registrationId": "…" }` emails a new code with a
fresh 10 minutes; the previous code stops working and the wrong-attempt count resets. `202`, same
body as step 1. At most one email per 60 seconds and 5 per hour to an address (`429` otherwise).

### `POST /api/auth/login`

```json
{ "login": "alice", "password": "correct-horse" }
```

`login` is the username or the email. `200 OK` with the same body as register. `401` for any wrong username/password combination.

### `GET /api/users/me`

Requires `Authorization: Bearer <accessToken>`. Returns the logged-in user, including `role` (`PLAYER`, `ANALYTICS` or `ADMIN`; see Roles). `401` if the token is missing, invalid or expired (tokens last 4 hours).

### `PUT /api/users/me/avatar`

```json
{ "avatar": "OWL" }
```

Switches the logged-in user's avatar to another preset and returns the updated user. Presets
(the `Avatar` enum): `SPADE HEART DIAMOND CLUB CHIP ACE DEALER CROWN` and
`FOX OWL CAT BEAR PANDA SHARK FROG PENGUIN`. `400` with `errors.avatar` for anything else.
The web app's profile page (`/profile`, via the avatar in the header) uses it.
