# Texas Hold'em Poker

A Texas Hold'em poker game, played in the browser.

## Repository layout

| Folder      | Contents |
|-------------|----------|
| `backend/`  | REST API and game logic: Java 21, Spring Boot, PostgreSQL (Maven project) |
| `frontend/` | Web UI (not started yet) |

`docker-compose.yml` at the root starts the services needed for local development.

## Running the backend locally

Requirements: JDK 21+ and Docker.

```bash
docker compose up -d                          # local PostgreSQL 16 on port 5432
cd backend
export JWT_SECRET=$(openssl rand -base64 32)  # signing key for login tokens (required)
./mvnw spring-boot:run                        # API on http://localhost:8080
```

Run the tests with `./mvnw test` from `backend/`. Database tests use Testcontainers and are skipped if Docker isn't running.

### Configuration

| Environment variable   | Default                                        | Purpose |
|------------------------|------------------------------------------------|---------|
| `JWT_SECRET`           | none (required, at least 32 bytes)             | Key used to sign login tokens |
| `DB_URL`               | `jdbc:postgresql://localhost:5432/holdem`      | Database connection |
| `DB_USERNAME`          | `holdem`                                       | |
| `DB_PASSWORD`          | `holdem`                                       | |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173`  | Browser origins allowed to call the API |

## API

Errors use [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details (`detail`, `status`, and for validation errors an `errors` object keyed by field).

### `POST /api/auth/register`

```json
{ "username": "alice", "email": "alice@example.com", "password": "correct-horse" }
```

- `username`: 3–32 letters, digits or `_`; unique ignoring case
- `email`: valid email; unique ignoring case
- `password`: 8–72 characters (at most 72 bytes)

`201 Created`. New accounts receive 50,000 play chips.

```json
{
  "accessToken": "eyJhbGciOi...",
  "tokenType": "Bearer",
  "expiresIn": 14400,
  "user": { "id": "…", "username": "alice", "email": "alice@example.com", "chipBalance": 50000 }
}
```

Errors: `400` invalid fields, `409` username or email already taken.

### `POST /api/auth/login`

```json
{ "login": "alice", "password": "correct-horse" }
```

`login` is the username or the email. `200 OK` with the same body as register. `401` for any wrong username/password combination.

### `GET /api/users/me`

Requires `Authorization: Bearer <accessToken>`. Returns the logged-in user. `401` if the token is missing, invalid or expired (tokens last 4 hours).
