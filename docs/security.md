# Security

## Accounts

- **Sign-up** is two steps: the details are kept in `pending_registrations` until the 6-digit code emailed to the address is entered. Codes are stored hashed, last 10 minutes, allow 5 wrong tries, and at most one is sent per 60 s and 5 per hour to an address.
- **Passwords** are 8–72 characters (BCrypt reads at most 72 bytes, so longer ones are refused) and stored as BCrypt hashes.
- **Forgot password** uses the same emailed code and limits. An unknown address gets the same answer as a known one and no email, so the form can't be used to find out who has an account.
- **Login** accepts the username or the email. Any wrong combination gets the same `401`. After 10 failures for one account (by username or email, from any address) or 30 from one address within 15 minutes, login answers `429` with `retryAfterSeconds` until that window ends, even for the right password (`auth.login-limit`, auth-starter's `LoginLimiter`). It's a time-out, not a lock. An unknown name is counted the same way, so the answer doesn't reveal which accounts exist. A correct password clears the account's count. The counts live in Valkey, so both backends share them (in memory without Valkey); if Valkey can't be reached, logins are let through. The address is the player's as Caddy (production HTTPS) saw it: Caddy and nginx each replace any `X-Forwarded-For` the browser sent, and nginx accepts the header only from Docker's own addresses. Locally, anyone on the machine itself can set it, since port 3000 counts as one of those.
- **Deleting an account** (by the player, with their password, or by an admin) keeps the row so hand history stays whole, but anonymises it: name and email are replaced, `deleted_at` is set, and the account is shown as "Deleted player" everywhere. Chips at tables are forfeited after the running hand.

## Tokens

- Login returns a JWT signed with HMAC SHA-256 (`HS256`), valid 4 hours. The signing key comes from OpenBao and is never in the repository.
- The token carries who you are, not your role. auth-starter's `AccountJwtConverter` asks `user/UserAuthAccounts` for the role on every request (from the database), so a role change, lock or deletion applies on the next request without waiting for the token to expire.
- The app keeps the token in the browser's `localStorage`. The strict Content-Security-Policy (only same-origin scripts) is what protects it from injected scripts.
- The WebSocket can't send an `Authorization` header from a browser, so the app first gets a **one-time socket ticket** (`POST /api/tables/socket-ticket`, valid 30 s, deleted when used) and opens `/ws?ticket=…`.

## Roles

Every account has one role; each role can do everything the ones before it can.

| Role | Can also |
|---|---|
| `PLAYER` | Play (every new account) |
| `ANALYTICS` | The Analytics page and `/api/analytics/**` |
| `ADMIN` | The Admin console and `/api/admin/**`: roles, chip adjustments, locking and deleting accounts, the bots, deploys |

- The first admin is made from the command line: `./scripts/set-role.sh <username or email> admin`, run where the stack runs. It uses `docker compose exec` into the `db` container, passes the name as a quoted variable (no SQL injection) and logs the change.
- Admins can change roles in the console. Nobody can change, adjust, lock or delete their own account, and the last active admin can't be demoted, locked or deleted.
- Every admin action needs a reason and goes to `admin_actions`, which a database trigger makes append-only.
- `UserEntity` is `@DynamicUpdate`, so an older copy of a user saved elsewhere can't undo a role change.

## Deploying from Admin

Deploy latest never runs anything on the server from the app. It only adds a `REQUESTED` row to `deploys`. A helper on the server, `scripts/deploy-helper.sh`, run every minute by a root systemd timer outside Docker, picks it up and runs `scripts/deploy.sh` with the commit it saw itself as the newest release (the highest version tag whose images are on GHCR; the release workflow only builds a tag on a `master` commit that passed CI). So an admin login, even a stolen one, can only deploy a release someone with push access tagged; it can't pick a commit, run commands or roll back. GitHub holds no key to the server, and the server opens no port for this: the helper reaches out (git fetch, the registry) and talks to Postgres with `docker compose exec`.

## Locking accounts

An admin can lock an account (`users.locked_at`) with a reason:

- Login answers `403` (only after the password check, so a lock doesn't reveal that an account exists), and password reset is refused.
- Existing tokens get `401`, and the player's WebSocket is closed on its next message.
- At their tables they are sat out and folded, then stood up after the hand.

Unlocking restores everything.

## Who sees what

- Each player receives only their own hole cards. Other players' cards are sent only once shown at the table, and the hand history follows the same rule (`hand_players.cards_shown`). The deck order never leaves the server.
- Private tables, and their hands and chat, are visible to members only; to anyone else they answer `404`, as if they didn't exist.
- Admin searches mask email addresses.
- Analytics show totals only, never individual players.
- The bots' training data (`bot_hands`, the export script) has no user ids, names or emails, and leaves out private tables.

## Secrets

- Secrets live in OpenBao at `secret/holdem` (the token signing key and the database password) and `secret/grafana`, generated on the first start by `infra/openbao/init.sh`.
- The backend logs in to OpenBao with an AppRole credential that can only read `secret/holdem`, issued fresh on every `docker compose up` (the old one is revoked). Spring Cloud Vault loads the values at startup.
- Postgres reads its password from a file on a Docker volume.
- The SMTP key (Brevo, production only) is issued outside the stack, so it's a root-only file on the host, `/etc/holdem/mail/smtp-password`, like the backups' `rclone.conf`. Only `openbao-init` mounts it and hands the backends a copy they alone can read. Mail goes out over STARTTLS with the server's certificate checked, and the backends refuse to send without it ([Operations › Email](operations.md#email)).
- Nothing secret is in the repository or in `.env` files. Tests set their own signing key.
- No OpenBao root token is kept: the first start sets everything up with it and revokes it. After that `openbao-init` logs in with its own `holdem-init` AppRole, which can only read or create the app's secrets and issue the backend's login.
- The unseal key and that login are kept so the stack starts unattended: locally in the `openbao-bootstrap` volume, in production in a root-only host folder (`/etc/holdem/openbao`). The key is still on the same machine (see [Roadmap](roadmap.md#before-real-production) and [Operations › OpenBao keys](operations.md#openbao-keys)).

## Web protections

- nginx sends a strict Content-Security-Policy, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff` and a `Referrer-Policy`, and hides its version.
- CORS allows only the app's own origins (`CORS_ALLOWED_ORIGINS`). nginx forwards `/api` with the browser's `Host`, and the backend trusts the forwarded headers: change either and browser POSTs get `403`.
- Every port in Docker Compose listens on `127.0.0.1` only.
- Request validation (`jakarta.validation`) on every request body; errors are problem details with no stack traces.

## What is logged

- Sign-ups, logins (including failed ones, with the reason), every request (method, path, status, time, user, IP), every error and game events.
- **Never** logged: passwords, codes, tokens. Email addresses are masked (`a***@example.com`, `LogValues`). Request DTOs that carry a password override `toString()` to hide it.
- Keep real accounts and email addresses out of the repository: in tests, docs and scripts use made-up ones.

## Known gaps

Swagger UI and `/v3/api-docs` are off in production (the `prod` Spring profile, `application-prod.yml`); local runs keep them.


The OpenBao unseal key stored on the same machine: see [Roadmap › Before real production](roadmap.md#before-real-production).
