# Getting started

## Requirements

- **Docker** (Docker Desktop on a Mac). This is all you need to run the whole app.
- **JDK 21** only to run the backend or its tests outside Docker. The repository ships the Maven wrapper (`backend/mvnw`), so Maven itself isn't needed.
- **Node** is optional: every frontend command can run in the `node:26.13.1-alpine` image instead (shown below).
- **Python 3.12+** only to work on the bot model in `training/`.

## Run everything

```bash
docker compose up --build -d     # build and start everything
docker compose ps                # all services should be running or healthy
docker compose down              # stop, keep the data
docker compose down -v           # stop and delete ALL data (database, secrets, logs, models)
```

The first start takes a few minutes: OpenBao (the secrets server) is set up and generates the database password and the token signing key, then Postgres, Valkey, two backends, the frontend and the logging tools start.

| What | Where |
|---|---|
| The app | http://localhost:3000 |
| API, backend 1 / backend 2 | http://localhost:8080 / http://localhost:8081 |
| Swagger UI (browse and try the API; off in production) | http://localhost:8080/swagger-ui.html |
| Emails (registration and reset codes) | http://localhost:8025 (Mailpit) |
| Logs | http://localhost:3001 (Grafana, user `admin`; password: `docker compose exec grafana cat /run/secrets/grafana/admin-password`) |
| Secrets UI | http://localhost:8200 (OpenBao; root token: `docker compose run --rm --no-deps --entrypoint cat openbao-init /bootstrap/root-token`) |

All ports listen on `127.0.0.1` only.

The OpenBao and Postgres volumes must always be deleted together (`docker compose down -v`). Deleting only one leaves a database whose password no longer matches.

## Your first account

1. Open http://localhost:3000 and register. No real email is sent: open http://localhost:8025 to read the 6-digit code (or `curl 'http://localhost:8025/api/v1/search?query=to:you@example.com'`).
2. You start with 50,000 play chips and a random avatar.
3. To see the Analytics and Admin tabs, make yourself an admin from the command line (once per fresh database):

   ```bash
   ./scripts/set-role.sh <your username or email> admin
   ```

   It changes one row in the running `db` container and logs the change in the admin activity log. See [Security › Roles](security.md#roles).

## Run parts outside Docker

### Backend from an IDE or terminal

```bash
docker compose up -d db                     # Postgres and OpenBao
eval "$(./scripts/backend-dev-env.sh)"      # OpenBao login for this shell (nothing is written to disk)
cd backend && ./mvnw spring-boot:run        # http://localhost:8080
```

Without `VALKEY_URL` the backend runs as a single server with an in-process message bus. Mail goes to `localhost:1025`, so also start `mailpit` if you want to register.

### Frontend dev server

```bash
cd frontend && npm ci && npm run dev        # http://localhost:5173; /api and /ws go to the backend on :8080
```

Without Node on your machine:

```bash
docker run --rm -it -p 5173:5173 -v "$PWD/frontend":/app -v holdem-fe-node-modules:/app/node_modules -w /app \
  -e API_PROXY_TARGET=http://host.docker.internal:8080 node:26.13.1-alpine sh -c "npm ci && npm run dev -- --host"
```

## Run the checks

These are the same checks CI runs (see [Operations › CI](operations.md#ci)).

| Part | Command | Notes |
|---|---|---|
| Backend | `cd backend && ./mvnw test` | Database and API tests use Testcontainers (a real Postgres) and are **skipped** if Docker isn't running. No OpenBao needed |
| Frontend | `cd frontend && npm ci && npm run format:check && npm run lint && npm run typecheck && npm test && npm run build` | Or in Docker, below |
| Training | `cd training && pip install -e '.[dev]' && python -m pytest -q && ruff check . && ruff format --check .` | See [Bots and the trained model](bots-and-training.md#training-on-your-own-computer) for the PyTorch install |
| Real browser | Playwright in `mcr.microsoft.com/playwright:v1.65.2-noble` against `http://host.docker.internal:3000` (add `--add-host=host.docker.internal:host-gateway`) | Catches what unit tests miss, such as proxy 403s and layout |

Frontend checks in Docker, from the repository root:

```bash
docker run --rm -v "$PWD/frontend":/app -v holdem-fe-node-modules:/app/node_modules -w /app \
  node:26.13.1-alpine sh -c "npm ci && npm run format:check && npm run lint && npm run typecheck && npm test && npm run build"
```

After changing a backend endpoint or DTO, start the stack and regenerate the frontend's API types (and commit them):

```bash
docker run --rm -v "$PWD/frontend":/app -v holdem-fe-node-modules:/app/node_modules -w /app \
  --add-host=host.docker.internal:host-gateway -e API_DOCS_URL=http://host.docker.internal:8080/v3/api-docs \
  node:26.13.1-alpine npm run gen:api
```
