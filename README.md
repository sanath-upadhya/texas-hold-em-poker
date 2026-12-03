# Texas Hold'em Poker

A Texas Hold'em poker game, played in the browser.

## Repository layout

| Folder      | Contents |
|-------------|----------|
| `backend/`  | REST API and game logic: Java 21, Spring Boot, PostgreSQL (Maven project) |
| `frontend/` | Web UI: React, TypeScript, Vite, Tailwind CSS (see `frontend/README.md`) |

Other folders: `infra/openbao/` (secrets server setup), `scripts/` (developer helpers).

## Running locally

Requirements: Docker. To run the backend outside Docker as well: JDK 21+.

### Everything in containers

```bash
docker compose up --build -d     # OpenBao, Postgres, backend, frontend, Mailpit; app on http://localhost:3000
docker compose down              # stop (data is kept)
docker compose down -v           # stop and delete all data, including secrets
```

Verification emails are not delivered anywhere locally: [Mailpit](https://mailpit.axllent.org) catches them. Read them (and the registration codes) at **http://localhost:8025**.

### Backend from your IDE or terminal

```bash
docker compose up -d db                     # Postgres + OpenBao only
eval "$(./scripts/backend-dev-env.sh)"      # OpenBao login for this shell (nothing written to disk)
cd backend && ./mvnw spring-boot:run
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

## Secrets

Secrets are kept in [OpenBao](https://openbao.org), an open-source secrets manager, never in the repository or in `.env` files.

- On the first `docker compose up`, `infra/openbao/init.sh` initialises OpenBao and generates random values for the JWT signing key and the database password, stored at `secret/holdem`.
- The backend logs in to OpenBao with an AppRole credential that can only **read** `secret/holdem`. Spring Cloud Vault loads the values as Spring properties at startup.
- Postgres receives its password as a file on a Docker volume.
- Every `docker compose up` issues the backend a new credential and revokes the old one.
- Locally, OpenBao's unseal key and root token are kept in the `openbao-bootstrap` Docker volume so the stack starts unattended. A production setup would use auto-unseal (cloud KMS), TLS, and platform identity instead of a stored credential.
- OpenBao's web UI is at http://localhost:8200. The root token for local use: `docker compose run --rm --no-deps --entrypoint cat openbao-init /bootstrap/root-token`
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
the account (50,000 play chips) and logs in: `201 Created`:

```json
{
  "accessToken": "eyJhbGciOi...",
  "tokenType": "Bearer",
  "expiresIn": 14400,
  "user": { "id": "…", "username": "alice", "email": "alice@example.com", "chipBalance": 50000 }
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

Requires `Authorization: Bearer <accessToken>`. Returns the logged-in user. `401` if the token is missing, invalid or expired (tokens last 4 hours).
