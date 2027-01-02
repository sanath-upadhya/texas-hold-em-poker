# Operations

Today the app runs as one Docker Compose stack on one machine. This page covers that stack, its settings, CI, and logs. What a real production setup still needs is in [Roadmap › Before real production](roadmap.md#before-real-production).

## Services

| Service | Image | What it does |
|---|---|---|
| `openbao` | `openbao/openbao` | Secrets server (UI on `:8200`) |
| `openbao-init` | `openbao/openbao` | Runs once per start: initialises and unseals OpenBao, generates secrets the first time, issues the backend a fresh AppRole credential |
| `db` | `postgres:16` | The database (`:5432`) |
| `valkey` | `valkey/valkey` | Pub/sub between the backends |
| `mailpit` | `axllent/mailpit` | Catches every email (inbox on `:8025`) |
| `backend`, `backend-2` | built from `backend/` | The API, `NODE_ID` `backend-1` and `backend-2` (`:8080`, `:8081`) |
| `frontend` | built from `frontend/` (nginx) | The app on `:3000`; forwards `/api` and `/ws` to both backends in turn |
| `loki`, `alloy`, `grafana` | Grafana images | Logs: Alloy ships every container's output to Loki; Grafana on `:3001`. Alloy also collects the metrics (see [Metrics](#metrics)); Grafana sends the [alerts](alerts.md) |
| `victoriametrics` | `victoriametrics/victoria-metrics` | Stores the metrics for 30 days (`:8428` locally) |
| `db-monitor-init` | `postgres:16` | Runs once per start: creates the read-only Postgres login (`holdem_monitor`, `pg_monitor` only) for database metrics |
| `postgres-exporter` | `prometheuscommunity/postgres-exporter` | Database metrics for Alloy, logged in as `holdem_monitor` |
| `backup` | built from `infra/backup/` | Nightly encrypted database backups, copied off the machine (always on in production; locally only with `--profile backup`). See [Backups](#backups) |

Every port listens on `127.0.0.1` only; in production, Caddy (its own repo, see [HTTPS](#https)) owns 80 and 443. Every long-running service has `restart: unless-stopped` and a memory limit: 1 GB for each backend (the JVM heap takes up to 75% of it, 768 MB), 512 MB for Postgres and Loki, 768 MB for Grafana (a fresh Grafana already used about 400 MB in production, Dec 2026), 384 MB for Alloy and VictoriaMetrics, 256 MB for the backup service, 64 MB for postgres-exporter, 128 MB for the rest (about 5 GB in production, plus 128 MB for Caddy in its own repo). They were trimmed in December 2026, from real use, so that Churn of Ages fits on the same 8 GB server (its own limits add up to about 1.7 GB; see "Other apps on this server"). The backends get 40 s to stop (`stop_grace_period`), enough for running hands to finish (`SHUTDOWN_WAIT`, 25 s) before their tables move to the other backend.

### Volumes

| Volume | Holds |
|---|---|
| `holdem-pgdata` | The database |
| `backups` | The newest 3 encrypted backups (and, locally, any plain-path backup destination) |
| `openbao-data`, `openbao-bootstrap` | OpenBao's storage; its unseal key and `openbao-init`'s own limited login (in production a host folder instead, see [OpenBao keys](#openbao-keys)) |
| `backend-credentials`, `db-secrets`, `grafana-secrets`, `monitoring-secrets` | Credentials handed to the services (`grafana-secrets`: its admin password and, in production, the SMTP key and Telegram bot token for alerts; `monitoring-secrets`: the metrics login's Postgres password) |
| `backend-logs` | The backend's log files |
| `bot-models` | Downloaded bot models, shared by both backends |
| `loki-data`, `alloy-data`, `grafana-data` | Logs and Grafana's settings |
| `metrics-data` | Metrics, 30 days (about 1 GB) |

`docker compose down` keeps them all; `docker compose down -v` deletes them all. OpenBao's and Postgres's volumes must always go together.

## Configuration

Settings are in `backend/app/src/main/resources/application.yml`, each with a comment. The ones normally set from the environment:

| Environment variable | Default | Purpose |
|---|---|---|
| `VAULT_ENABLED`, `VAULT_URI`, `VAULT_ROLE_ID`, `VAULT_SECRET_ID` | off, `http://localhost:8200` | Load secrets from OpenBao |
| `DB_URL`, `DB_USERNAME` | `jdbc:postgresql://localhost:5432/holdem`, `holdem` | Database |
| `JWT_SECRET`, `DB_PASSWORD` | none, `holdem` | Only without OpenBao |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `MAIL_STARTTLS` | `localhost`, `1025`, no login, `Hold'em <no-reply@holdem.local>`, `false` | Outgoing mail (see [Email](#email)) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Browser origins allowed to call the API |
| `NODE_ID` | host name + random suffix | This backend's name; must be unique per running backend |
| `VALKEY_URL` | none (single server) | e.g. `redis://valkey:6379` |
| `MAX_TABLES` | 100 | Most tables one backend runs |
| `SHUTDOWN_WAIT` | 25s | How long running hands get on a graceful stop |
| `BOT_MODELS_DIR` | `bot-models` | Where downloaded models are kept |
| `LOG_FILE` | none | Also write logs to this file |

Game settings worth knowing, all under `app.` in `application.yml`:

| Setting | Default |
|---|---|
| `auth.signup-bonus-chips` | 50,000 |
| `top-up.threshold`, `top-up-to`, `cooldown` | 1,000, 10,000, 24h |
| `tables.action-timeout`, `time-bank`, `next-hand-delay`, `bot-think-time` | 30s, 45s, 4s, 1.2s |
| `public-tables.levels`, `speeds` | The three stake levels and Normal/Turbo (see [Features](game-rules.md#public-tables)). Don't rename an id that has tables |
| `private-tables.*` | 30 min empty to close, 2–9 seats, invites lapse after 24h, 20 waiting |
| `practice.*` | Up to 8 bots, 100 big blinds, closes after 10 min idle |
| `bot-learning.*` | Brains, hand retention (90 d), tuning schedule and sizes, model download (see [Bots](bots-and-training.md)) |
| `presence.*`, `admin.max-chip-adjustment` | Online window for friends, admin chip adjustments (friends' and chat's own limits are the top-level `friends.*` and `chat.*`) |

Sign-in settings are the top-level `auth.*` (auth-starter): `token-ttl` 4h, `login-limit.*` 10
failures per account and 30 per address in 15 minutes; `codes.*` the emailed codes (10 min, 5
wrong tries, 60 s between emails, 5 an hour); `mail.from` (env `MAIL_FROM`). The JWT secret stays at `app.auth.jwt-secret`
(env `JWT_SECRET`, or OpenBao) and `auth.jwt-secret` points at it.

## Scaling to more backends

The stack runs two backends to prove tables move between servers. More can be added with a unique `NODE_ID` each, all pointing at the same Postgres and Valkey. Each takes its fair share of tables and rebalances every 30 s. A backend that dies loses its tables to the others after about 10 s, and their running hands continue from the command log. See [Architecture › How a table runs](architecture.md#how-a-table-runs).

## Logs

- The backend logs one line per event (`Thing happened: key=value ...`) with the request id in brackets. The API returns the same id in the `X-Request-Id` header.
- Alloy ships every container's output to Loki; Grafana (http://localhost:3001) has the **Hold'em logs** dashboard: volume per service, warnings and errors, sign-ups and logins, and a searchable list.
- Query examples (Explore, LogQL): `{service=~"backend.*", level="ERROR"}`, `{service="backend"} |= "Login failed"`, `{service="backend"} | request_id="3f9c2a1b"`.
- Loki keeps 14 days. The backend also writes `/var/log/holdem/holdem.log` on the `backend-logs` volume, rotated daily and at 10 MB, 14 days and 200 MB at most.
- `./scripts/check-logs.sh [username]` checks that every service reaches Loki.
- Make a logger louder or quieter with an environment variable, for example `LOGGING_LEVEL_COM_POKER_HOLDEM=DEBUG`.

The root [README](../README.md#logs) has the full list of what is logged and more commands.

## Metrics

Alloy collects numbers every 30 seconds and writes them to VictoriaMetrics, which keeps them for 30 days. Grafana reads them through its **Metrics** data source (VictoriaMetrics answers Prometheus queries, PromQL). Everything is in `infra/alloy/config.alloy`, one `job` per source:

| `job` | What | How |
|---|---|---|
| `host` | The machine: CPU, memory and swap, load, disks, file systems | Alloy's built-in node exporter, reading the host's `/proc`, `/sys` and `/` (mounted read-only) |
| `containers` | Each container (label `service`): CPU, memory against its limit, network, start time, kills for memory | Alloy's built-in cAdvisor (needs the host's cgroups, the Docker socket and containerd's socket) |
| `postgres` | Up, connections, database size, locks, transactions | The `postgres-exporter` container, logged in as `holdem_monitor` (statistics only, no table data; its password is derived from the database password by `openbao-init`, the role made by `db-monitor-init`) |
| `valkey` | Up, memory, clients | Alloy's built-in redis exporter |
| `probe` | `probe="openbao"`: OpenBao answers unsealed. `probe="site"`: the site answers (the frontend locally, `PUBLIC_ORIGIN` over HTTPS in production, with the certificate's expiry in `probe_ssl_earliest_cert_expiry`) | Alloy's built-in blackbox exporter |
| `backend` | Each backend (`instance` `backend-1`, `backend-2`): HTTP requests per endpoint with latency buckets, JVM (heap, GC, threads), the database pool (HikariCP), and the app's own `holdem_*` numbers below | Spring Boot Actuator + Micrometer, `/actuator/prometheus` on port 8080. No token needed, but it's only reachable inside the Compose network: nginx forwards `/api` and `/ws` only, and the backends publish no port in production |
| `alloy`, `loki`, `grafana`, `victoriametrics` | The monitoring services themselves | Their own `/metrics` |

The app's own numbers (`metrics/AppMetrics`, gauges in `metrics/AppGauges`):

| Metric | What |
|---|---|
| `holdem_players_seated` | Players with a seat at an open table, whole site (the same on both backends: take the max) |
| `holdem_tables_running`, `holdem_practice_tables_running`, `holdem_sockets_open` | Tables, practice tables and table WebSockets on this backend |
| `holdem_hands_total{kind}` | Finished hands, `table` (public and private) or `practice` |
| `holdem_logins_total{result}` | `success`, `wrong_password`, `unknown_user`, `password_too_long`, `locked`, `rate_limited` |
| `holdem_signups_total`, `holdem_emails_total{kind,result}` | New accounts; verification and password reset emails `sent` or `failed` |
| `holdem_invite_signups_total`, `holdem_invite_bonuses_total{result}`, `holdem_invite_code_pauses_total` | New accounts that came through an invite; invite bonuses `paid`, `held`, `not_paid` (monthly cap, denied) or `expired`; personal invite codes paused for too many sign-ups (Hold'em overview › Invites; alerts "Many invite bonuses held", "Invite code paused") |
| `holdem_action_timeouts_total` | Players whose clock and time bank ran out |
| `holdem_table_wait_seconds` | How long work waited for a table's thread (histogram) |
| `holdem_table_leases_claimed_total`, `holdem_table_handoffs_total`, `holdem_bus_errors_total{what}` | Tables moving between servers; failed messages over Valkey |
| `holdem_bot_model_fallbacks_total{difficulty}` | Practice bots that played their rules instead of the trained model |

Grafana opens on **Hold'em overview**: up/down tiles, players, tables and hands, requests (rate, 5xx, p95), sign-ups, logins and emails. **Backend internals** has the tables' threads, leases, bots, JVM, database pool and the slowest and busiest endpoints. **Server and containers** has the server, the containers, Postgres and Valkey. Ad hoc queries go in Explore with the Metrics data source, for example `container_memory_working_set_bytes{service="backend"}` or `pg_stat_activity_count`.

`./scripts/check-metrics.sh` checks that every source reports (with `GRAFANA_PASSWORD` set, also that Grafana reads them); CI runs it. On Docker Desktop (macOS) cAdvisor may not see the containers: `SKIP_CONTAINERS=1` skips those checks.

Grafana also alerts on these numbers and on the logs, by email and Telegram: see [Alerts](alerts.md).

## CI

`.github/workflows/ci.yml` runs on every branch push (not on tag pushes). Jobs run only when their files changed:

| Job | Runs when | What it does |
|---|---|---|
| `backend` | `backend/**`, training fixtures | `./mvnw verify` with Testcontainers (real Postgres) |
| `frontend` | `frontend/**` | Prettier, oxlint, type check, Vitest, production build |
| `training` | `training/**`, the Java engine | ruff, pytest (parity with the Java engine, small training runs) |
| `docker-stack` | backend, frontend, infra, compose | Builds and starts the whole stack, then: registers a user through Mailpit, plays across two backends, checks public tables open as they fill, kills a backend mid-hand and checks the hand carries on, resets a password, deletes an account, checks the logs reach Loki and Grafana, the metrics reach VictoriaMetrics, and the alerts load and can send email |
| `ci-ok` | always | Passes if every job that ran passed. **The only required check on `master`** |

Other workflows:

- `auto-pr.yml`: pushing any branch other than `master` opens a pull request to `master` if there isn't one.
- `release.yml`: **Release images**, when a version tag like `v1.4.0` is pushed (see [Releases](#releases)). Merging to `master` only runs CI.
- `publish-libs.yml`: **Publish libraries**, when a library tag like `libs-v1.0.0` is pushed (see [Reusable libraries › Releasing](libraries.md#releasing)).
- `train-model.yml`: **Train bot model**, started by hand (see [Bots › The Train bot model workflow](bots-and-training.md#the-train-bot-model-workflow)).

## Production settings

`docker-compose.prod.yml` goes on top of `docker-compose.yml` on a real server. `scripts/deploy.sh` uses both (see [Deploying](#deploying)); for other commands on the server, `export COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml` and load `/etc/holdem/holdem.env` plus `HOLDEM_VERSION` first. It changes this from the local stack:

- The app runs the released images (`HOLDEM_VERSION`), nothing is built on the server, and the backup service always runs.

- The backends run with the `prod` Spring profile (`application-prod.yml`): no Swagger UI and no `/v3/api-docs`.
- Mailpit isn't started; email goes to `MAIL_HOST`/`MAIL_PORT`, which must be set, over STARTTLS with a login (see [Email](#email)).
- Postgres, the backends and Loki publish no ports. Grafana (`:3001`) and OpenBao (`:8200`) stay on `127.0.0.1`, to reach over an SSH tunnel. The frontend stays on `127.0.0.1:3000` too; players come in through Caddy on ports 80 and 443 (see [HTTPS](#https)).
- `CORS_ALLOWED_ORIGINS` is `PUBLIC_ORIGIN`, by default `https://poker.sanathupadhya.com`.
- OpenBao's unseal key and `openbao-init`'s login live in `OPENBAO_KEYS_DIR` (default `/etc/holdem/openbao`), a host folder only root can read, instead of the `openbao-bootstrap` volume (see [OpenBao keys](#openbao-keys)).

### HTTPS

HTTPS isn't part of this repository. **Caddy** answers on ports 80 and 443 for every site on the server (Hold'em, Churn of Ages and the personal site at `sanathupadhya.com`) and has its own repo, `sanath-upadhya/server-edge`, checked out at `/opt/server-edge`, with one site file per site. A change there goes live with its `scripts/deploy.sh` (git pull, check, reload), without a Hold'em release; its README has the details. Until December 2026 it was the `caddy` service here, with `infra/caddy/Caddyfile`.

What Hold'em relies on:

- Caddy forwards everything for `poker.sanathupadhya.com`, `/ws` included, to the frontend on `127.0.0.1:3000`, with `X-Forwarded-For` set to the player's address alone and `X-Forwarded-Proto: https`. nginx trusts those two headers from Docker's own addresses (`set_real_ip_from`, `frontend/nginx.conf`), so the request log and the failed-login limit per address see the player. Keep the frontend published on `127.0.0.1:3000` only.
- Caddy runs on the host's network, so it sees real addresses over IPv6 as well and ufw decides who reaches 80 and 443. It gets and renews the Let's Encrypt certificate by itself; the certificates stay in the Docker volume `holdem_caddy-data`, made by this project before Caddy moved. Never delete it (Let's Encrypt allows only 5 certificates per name per week), and don't run `docker compose down -v` here with a checkout from before the move, whose compose file still lists it.
- Plain HTTP redirects to HTTPS, and every answer carries `Strict-Transport-Security: max-age=31536000`.
- DNS must point straight at the server (Cloudflare's **DNS only**, grey cloud). With Cloudflare's proxy (orange cloud) every request would come from a Cloudflare address: the failed-login limit would count all players as one. Switching it on needs Caddy to trust Cloudflare's ranges (`trusted_proxies` with `client_ip_headers CF-Connecting-IP`) first.
- A Hold'em deploy doesn't touch Caddy: replacing the frontend container is a blip of about a second, and Caddy carries on forwarding to the new one.

Check it from anywhere: `curl -sI https://poker.sanathupadhya.com` answers `200` with `strict-transport-security`, and `curl -sI http://poker.sanathupadhya.com` answers `308` to the `https://` address. Caddy's own messages are in `cd /opt/server-edge && docker compose logs caddy`, and in Grafana with `project="server-edge"` (discovery `server_edge` in `infra/alloy/config.alloy`). The site probe and the certificate alerts here keep watching the public address.

### Email

Registration and password reset codes go out through [Brevo](https://www.brevo.com)'s SMTP relay in production, from `Texas Hold Em Poker <no-reply@poker.sanathupadhya.com>` (`MAIL_FROM`; the sender must be verified in Brevo, and `poker.sanathupadhya.com` is authenticated there with its DKIM and DMARC records in Cloudflare, DNS only).

- `holdem.env` has `MAIL_HOST=smtp-relay.brevo.com` and `MAIL_USERNAME` (the **Login** on Brevo's SMTP page). `MAIL_PORT` defaults to 587.
- `MAIL_STARTTLS` is `true` in production: the backends upgrade the connection with STARTTLS, check the server's certificate and name, and refuse to send at all if the server doesn't offer STARTTLS, so the login and the codes never cross the network in plain text. Only Mailpit needs `false` (the local stack's default).
- The **SMTP key** is a secret issued by Brevo, so it isn't generated into OpenBao like the others. It lives in `/etc/holdem/mail/smtp-password` (`MAIL_SECRETS_DIR`; folder mode 700, file 600, owner root), mounted read-only into `openbao-init` alone, which copies it next to the backends' OpenBao login as `spring.mail.password` (read by Spring as one property per file, owner the backend user, mode 400). A changed key takes effect on the next deploy. Keep a copy in a password manager; Brevo deletes a key that hasn't been used for 90 days, and this one expires on 10 December 2027.
- A backend with `MAIL_USERNAME` set and no key refuses to start (`config/MailSettingsCheck`), and `scripts/deploy.sh` checks for the file before it changes anything.
- netcup servers come with a firewall policy, **netcup Mail Block**, that blocks SMTP. If port 587 to Brevo doesn't get out, delete it in the SCP ([VPS setup, step 3](vps-setup.md#3-firewall)).
- Brevo's **Transactional › Logs** shows every email handed over and whether it was delivered. In the backends' logs a failed send is a `Verification email failed` warning with the mail server's answer; the player gets a 503 and can try again.

`SmtpStartTlsTest` sends through Mailpit set up to require STARTTLS and a login, and checks that a server without STARTTLS is refused.

After the server reboots, Docker restarts the services, but OpenBao comes back sealed and the backends can't start until `openbao-init` unseals it: run `./scripts/deploy.sh` with the running commit (`git rev-parse --short HEAD`) once. With OpenBao in server-edge ([OpenBao in server-edge](#openbao-in-server-edge)), its `openbao-unseal` timer unseals it by itself instead.

### OpenBao keys

No root token is kept anywhere. On the very first start `openbao-init` initialises OpenBao, uses the initial root token to set everything up (the secrets engine, the backend's read-only policy and AppRole, and a `holdem-init` AppRole for itself), then revokes it. On every later start it unseals OpenBao with the unseal key and logs in as `holdem-init` (`infra/openbao/policies/holdem-init.hcl`), which can read or create `secret/holdem` and `secret/grafana` and issue the backend a fresh login, but can't change a policy, an AppRole, a mount or an auth method. A stack set up before this change still has `root-token` in its keys folder: the next start uses it once for the same setup, revokes it and deletes the file.

What's in the keys folder (`openbao-bootstrap` volume locally, `/etc/holdem/openbao` in production, mode 700, owner root): `unseal-key`, `init-role-id`, `init-secret-id`.

- **Keep an offline copy of `unseal-key`** (a password manager). Without it a sealed OpenBao can't be opened; with it, anyone who also has OpenBao's data can read every secret. That is still the main gap: the key is on the same machine, only out of Docker's volumes and readable by root alone. Auto-unseal from a cloud KMS would remove it.
- To look at the secrets (OpenBao UI at `:8200` over an SSH tunnel, method Token, or the `bao` CLI): `sudo ./scripts/openbao-token.sh` prints a `holdem-init` token valid for 10 minutes.
- If the keys folder is lost but OpenBao's data isn't, put `unseal-key` back from the offline copy. If the `init-*` files are lost too, the simplest way back is a fresh OpenBao: stop the stack, delete the `openbao-data` volume and the keys folder, and start again. New secrets are generated: the database password changes (set the new one in Postgres with `ALTER USER holdem PASSWORD '...'` from `docker compose exec db psql -U holdem`, reading it with `openbao-token.sh` and `bao kv get secret/holdem`), and everyone signs in again because the token signing key changed.
- Changing what `holdem-init` or the backend may do (a new policy rule, a new AppRole) needs a root token, which isn't kept. OpenBao 2.5.3+ refuses to mint one from the unseal key unless the listener sets `disable_unauthed_generate_root_endpoints = false`, and from 2.6 the `bao operator generate-root` command only uses the signed-in endpoint, so call `/v1/sys/generate-root/attempt` and `/update` with curl and decode the token yourself. Turn the setting off again and revoke the token when done. Or start a fresh OpenBao, as above: the first start writes the policies from `infra/openbao/policies/`.

### OpenBao in server-edge

OpenBao can run in `sanath-upadhya/server-edge` (`/opt/server-edge/openbao/`, its own Compose project `openbao`) instead of inside this project, so other apps can keep their secrets in it and a Hold'em deploy never restarts it. It's the same OpenBao: the same data volume (`holdem_openbao-data`), secrets, policies and logins, so nothing is set up again. server-edge unseals it at boot and whenever it comes back sealed (`openbao-unseal.timer`, every minute), and takes a nightly snapshot.

This project switches over with one line in `/etc/holdem/holdem.env`:

```bash
COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml:docker-compose.openbao-external.yml
```

`docker-compose.openbao-external.yml` then keeps this project's `openbao` service from starting, puts `openbao-init`, both backends and Alloy on the Docker network `openbao` (where server-edge's OpenBao answers as `openbao`, so every address stays `http://openbao:8200`), and makes the data volume external here. `openbao-init` then never initialises OpenBao and unseals it only if `unseal-key` is still in the keys folder; otherwise it waits up to 90 seconds for server-edge. `scripts/deploy.sh` leaves OpenBao out of its pull and `up`. The `holdem` shortcut has to read `COMPOSE_FILE` from the file too ([VPS setup](vps-setup.md), step 8).

The switch, in order (server-edge's README, "OpenBao", has the same steps with the commands on its side):

1. Release a version with this file and deploy nothing yet. Merge and pull the server-edge change (its deploy-on-merge starts nothing for OpenBao).
2. On the server: `docker network create openbao`, and copy the unseal key: `install -m 600 /etc/holdem/openbao/unseal-key /etc/server-edge/openbao/unseal-key`.
3. Stop this project's OpenBao: `holdem`, then `docker compose stop openbao` and `docker compose rm -f openbao`. The backends keep running on the secrets they've loaded; until step 6 a backend that restarts can't start.
4. In `/opt/server-edge`, start the shared OpenBao and its unseal timer (server-edge's README), and check `curl -s http://127.0.0.1:8200/v1/sys/health` says `"sealed":false`.
5. Add the `COMPOSE_FILE` line above to `/etc/holdem/holdem.env` and update the `holdem` shortcut.
6. Deploy the release from step 1 (`./scripts/deploy.sh vX.Y.Z` or Admin › Deploy). Then check `sudo ./scripts/openbao-token.sh` prints a token, a sign-in works, and Grafana's `probe="openbao"` is green.

Never run both OpenBaos at once: they share one data volume. To go back: stop server-edge's (`docker compose -p openbao -f openbao/docker-compose.yml down` in `/opt/server-edge`, never `-v`, and disable its `openbao-unseal.timer`), remove the `COMPOSE_FILE` line, and deploy again; this project's OpenBao starts on the same data.

### Monitoring in server-edge

Logs, metrics and alerts can run in `sanath-upadhya/server-edge` (`/opt/server-edge/monitoring/`,
its own Compose project `monitoring`, its README's "Monitoring") instead of in this project, so
every app on the server shares one Loki, VictoriaMetrics, Alloy and Grafana. It's the same data:
server-edge uses this project's four volumes (`holdem_loki-data`, `holdem_metrics-data`,
`holdem_grafana-data`, `holdem_alloy-data`), with the same dashboards and alert rules.

This project switches over by adding `docker-compose.monitoring-external.yml` to the end of the
`COMPOSE_FILE` line in `/etc/holdem/holdem.env` (after the OpenBao file). Its `loki`, `alloy`,
`victoriametrics` and `grafana` then never start here; `backend`, `backend-2`, `valkey` and
`postgres-exporter` join the Docker network `monitoring` as `holdem-backend`, `holdem-backend-2`,
`holdem-valkey` and `holdem-postgres-exporter`, where server-edge's Alloy scrapes them; and
`scripts/deploy.sh` no longer needs `ALERT_EMAIL` (the alert settings are in server-edge's
`/etc/server-edge/monitoring.env`). Local development and CI keep this project's own copy.

The switch, in order, is in server-edge's README ("Monitoring", "Moving it here, once"): create
the network and the settings file, add the file to `COMPOSE_FILE`, deploy a release that has it,
stop this project's monitoring (`docker compose --profile local-monitoring stop grafana alloy loki
victoriametrics`, then `rm -f` the same), and start server-edge's. Never run both at once: they
share the volumes and port 3001. To go back: stop server-edge's (`docker compose -p monitoring -f
monitoring/docker-compose.yml down` in `/opt/server-edge`, never `-v`), remove the file from
`COMPOSE_FILE` and deploy again.

## Other apps on this server

The server also runs **Churn of Ages** (repo `sanath-upadhya/churn-of-ages`, setup in its `docs/hosting.md`): its own Compose project `churn` in `/opt/churn`, with its own MongoDB, PostgreSQL, backups and deploys, at `https://churn.sanathupadhya.com`. What it shares with Hold'em:

- **Caddy.** Only one program can own ports 80 and 443, so one Caddy serves every site: the one in `sanath-upadhya/server-edge` ([HTTPS](#https)), whose `churn.caddy` forwards Churn of Ages' name to its nginx on `127.0.0.1:3200`.
- **Memory.** Hold'em's limits add up to about 5.4 GB and Churn of Ages' to about 1.7 GB, on an 8 GB server with 2 GB of swap. Limits are ceilings, not reserved memory; real use was about 2.1 GB for Hold'em in December 2026. The "Memory low", "Swap in use" and "Container near its memory limit" alerts cover its containers too.
- **Monitoring.** Alloy ships its containers' logs to Loki with `project="churn"` (discovery `churn` in `infra/alloy/config.alloy`), cAdvisor already sees its containers, and with `PROBE_CHURN_URL=https://churn.sanathupadhya.com/` in `/etc/holdem/holdem.env` its address is probed like the site's, with the [Churn of Ages not answering](alerts.md#churn-of-ages-not-answering) and certificate alerts. Its backup service's failures raise [Churn of Ages backup failed](alerts.md#churn-of-ages-backup-failed), separate from Hold'em's [Backup failed](alerts.md#backup-failed).
- **Cricket Predictor and Mind Palace.** Their public addresses are probed the same way with `PROBE_CRICKET_URL=https://cricket.sanathupadhya.com/` and `PROBE_MIND_URL=https://mind.sanathupadhya.com/` in `/etc/holdem/holdem.env`. Nothing alerts on those probes yet: they feed the 90-day uptime bars on sanathupadhya.com/status/ (server-edge's `scripts/uptime-history.sh`).
- **Backups and mail.** Its backups use the same age key and B2 credentials (`/etc/holdem/rclone.conf`) under their own folder, and its emails the same Brevo login.

## Releases

Merging to `master` runs CI and nothing else: it doesn't build images and can't be deployed. A **release** is a version tag on a `master` commit. Pushing the tag starts the **Release images** workflow (`.github/workflows/release.yml`), which:

1. checks the tag: it must look like `v1.4.0` and name a commit on `master` whose CI passed (if CI is still running on it, the workflow waits up to an hour);
2. builds `ghcr.io/sanath-upadhya/holdem-backend`, `holdem-frontend` and `holdem-backup` from that commit and pushes each as `:v1.4.0`, `:sha-<7-character commit>` and `:latest`.

Only then do **Admin › Deploy** and `scripts/deploy.sh` offer it. Nothing is built on the server.

### Version names

`vMAJOR.MINOR.PATCH`, always with the `v` and all three numbers (`v1.4.0`, not `1.4` or `v1.4`). Other tags (`bot-model-v12`, `v1.5.0-rc1`) are ignored: no images, never offered. Newest means the highest version, not the latest tag pushed.

- **PATCH** (`v1.4.0` → `v1.4.1`): only fixes.
- **MINOR** (`v1.4.1` → `v1.5.0`): new features (most releases).
- **MAJOR** (`v1.5.0` → `v2.0.0`): something big players or the server notice, such as a change you can't roll back from.

Never move or reuse a tag. If a release turns out broken, fix it on `master` and release the next PATCH.

### Cutting a release, step by step

1. **Merge** everything that goes in to `master`, and check that the newest `master` run of **CI** is green (GitHub › Actions › CI, branch `master`).
2. **Pick the version**: the newest one so far, plus one.
   ```bash
   git fetch --tags origin && git tag -l 'v*' --sort=-v:refname | head -3
   ```
3. **Tag it**, either way:
   - From your computer (an annotated tag; its message becomes the release's title in Admin › Deploy):
     ```bash
     git checkout master && git pull
     git tag -a v1.4.0 -m "Chat mutes and a faster lobby"
     git push origin v1.4.0
     ```
   - Or on GitHub: **Releases › Draft a new release › Choose a tag**, type `v1.4.0` and pick **Create new tag: v1.4.0 on publish**, **Target** `master`, a title, **Generate release notes** if you like, then **Publish release**. Publishing creates the tag, which starts the workflow the same way. A GitHub Release isn't needed; the tag is what counts.
4. **Check that the images were built**: GitHub › **Actions › Release images**, the run named after the tag (`v1.4.0`), all four jobs green (`check`, and `images` for backend, frontend and backup). It takes about 5 to 10 minutes, longer if CI was still running. The packages page (the repository's **Packages**, `holdem-backend` etc.) lists `v1.4.0`, or from any computer:
   ```bash
   docker manifest inspect ghcr.io/sanath-upadhya/holdem-backend:v1.4.0 > /dev/null && echo built
   ```
5. **Deploy**: within about two minutes **Admin › Deploy** shows `v1.4.0` as the newest release with the merges since the live version; press **Deploy latest**. Or on the server, as root: `cd /opt/holdem && ./scripts/deploy.sh v1.4.0` (see [Every deploy](#every-deploy)).

If **Release images** fails:

- "isn't a version tag" or "isn't on master": the tag is wrong. Delete it (`git push origin :refs/tags/v1.4.0` and `git tag -d v1.4.0`; nothing was built) and tag a `master` commit with the right name.
- "CI didn't pass": fix it on `master`, then tag the fixed commit as the next PATCH.
- A build broke for an outside reason (a registry or network hiccup): **Re-run failed jobs**, or **Run workflow** with the tag.

## Deploying

The server runs released images only (see [Releases](#releases)). Releases from before tags existed are still on GHCR as `sha-<7-character commit>` and can be deployed by their commit.

### First time on a new server

[Setting up the production server](vps-setup.md) has every step for a fresh VPS; the short version:

1. Install Docker with the Compose plugin, and clone the repository to, for example, `/opt/holdem`.
2. Make the images readable: on GitHub, under the repository's **Packages**, set each `holdem-*` package to public once; or run `docker login ghcr.io` on the server with a token that only has `read:packages`.
3. Write `/etc/holdem/holdem.env` (settings, not secrets; `chmod 600`):
   ```bash
   MAIL_HOST=smtp-relay.brevo.com
   MAIL_USERNAME=1a2b3c001@smtp-brevo.com
   PUBLIC_ORIGIN=https://poker.sanathupadhya.com
   BACKUP_AGE_RECIPIENT=age1...
   BACKUP_REMOTE=storagebox:holdem-backups
   ```
   and `/etc/holdem/rclone.conf` for the backups (see [Backups](#backups)), and `/etc/holdem/mail/smtp-password` with the SMTP key (see [Email](#email)). Create the OpenBao keys folder: `sudo install -d -m 700 -o root /etc/holdem/openbao`.
4. Point the DNS name in `PUBLIC_ORIGIN` at the server and open ports 80 and 443 in the firewall (TCP, and UDP 443 for HTTP/3).
5. Run `./scripts/deploy.sh`, then copy `/etc/holdem/openbao/unseal-key` somewhere safe off the server (see [OpenBao keys](#openbao-keys)).

### Every deploy

```bash
cd /opt/holdem
./scripts/deploy.sh              # the newest release (highest version tag)
./scripts/deploy.sh v1.3.0       # a given release, also how to go back to an earlier one
./scripts/deploy.sh 1a2b3c4      # a commit with released images (a release's, or an old sha- build)
```

The script fetches the tags, checks out the release's commit (the Compose files and `infra/` configs come from the checkout) and carries on with that commit's own copy of the script, so a change to the deploy steps applies to the deploy that brings it. It then pulls its images (and stops if there are none), backs up the database, updates OpenBao, Postgres, Valkey and the log services, then replaces `backend`, waits until it is healthy, then `backend-2`, then the frontend, and stops there: Caddy has its own repo ([HTTPS](#https)). A stopping backend lets running hands finish and hands its tables to the other one, and nginx sends requests to whichever backend is up, so players stay connected; replacing the frontend container is a blip of about a second. Going back to an earlier commit only works when no migration since then has to be undone (migrations only go forward); otherwise restore the backup the deploy made.

### Deploy from Admin

Admins can deploy without SSH: **Admin › Deploy** shows what's live, the newest released version and the merges between them (a **Database change** tag marks ones with a migration), and **Deploy latest** asks the server to deploy it. The app never runs anything on the server itself ([Security › Deploying from Admin](security.md#deploying-from-admin)). A helper does, `scripts/deploy-helper.sh`, run by the systemd timer `holdem-deploy.timer` a minute after each run ends. Each time it:

1. checks in: writes the version the running backend was built from, the newest release (the highest version tag whose three images are on GHCR) and the merges between them to the database;
2. takes a requested deploy, if any, and runs `./scripts/deploy.sh <that commit>`. The deploy records each step and how it ended, and the tab shows them; a failure says which step stopped and why.

Install it once on the server (as root, in `/opt/holdem`; edit the paths in the `.service` file if the checkout is elsewhere):

```bash
cp infra/deploy-helper/holdem-deploy.service infra/deploy-helper/holdem-deploy.timer /etc/systemd/system/
systemctl daemon-reload && systemctl enable --now holdem-deploy.timer
systemctl list-timers holdem-deploy.timer     # next run
journalctl -u holdem-deploy -n 50             # what it did, including each deploy's output
```

Things to know:

- One deploy at a time: `deploy.sh` and the helper share a lock (`/run/lock/holdem-deploy.lock`), so a deploy from the command line waits for one from Admin and the other way round. Command-line deploys show in the tab's list too, as "Command line".
- The tab warns when the helper hasn't checked in for 3 minutes and turns the button off: the timer isn't installed or running, it fails every time (`journalctl -u holdem-deploy`), or the database is down.
- A requested deploy can be cancelled until the helper starts it. A deploy cut off by a restart is marked failed on the helper's next run.
- Going back to an older version stays a command-line step (`./scripts/deploy.sh v1.3.0`), because a database change can't be undone that way.
- The helper remembers which releases have images in `/var/lib/holdem-deploy/released-tags`; deleting the file is harmless.

Old images stay on the server; `docker image prune -a --filter until=720h` removes those over 30 days old.

## Backups

The `backup` service (`infra/backup/`) dumps the database every night at `BACKUP_AT` (03:30 UTC by default) with `pg_dump`, encrypts the dump with [age](https://age-encryption.org) to `BACKUP_AGE_RECIPIENT`, keeps the newest 3 in the `backups` volume and copies each one off the machine with [rclone](https://rclone.org) to `BACKUP_REMOTE`. Off the machine, every backup goes to `daily/`, Sunday's also to `weekly/` and the 1st of the month's also to `monthly/`, keeping 7, 4 and 6 (`BACKUP_KEEP_DAILY`, `_WEEKLY`, `_MONTHLY`). A failed backup is tried again an hour later; the container turns unhealthy when the last good backup is more than 26 hours old.

What's in a backup: the whole database (accounts, chips, hands, settings). Not in it: OpenBao's secrets, which a new server generates afresh (everyone just signs in again), downloaded bot models (fetched again) and logs.

### Setting it up on the server

1. On your own computer (not the server), make the key pair and keep the file somewhere safe, such as a password manager; without it no backup can be read:
   ```bash
   docker compose run --rm --no-deps --entrypoint age-keygen backup > holdem-backup-key.txt
   grep 'public key' holdem-backup-key.txt   # the age1... value is BACKUP_AGE_RECIPIENT
   ```
2. Create the destination, for example a Hetzner Storage Box (SFTP) or an S3-compatible bucket, and write its rclone settings to `/etc/holdem/rclone.conf` on the server (`chmod 600`), starting from `infra/backup/rclone.conf.example`.
3. Set `BACKUP_AGE_RECIPIENT` and `BACKUP_REMOTE` (for example `storagebox:holdem-backups`) where the stack is started. `docker-compose.prod.yml` refuses to start without them.
4. Check it: `docker compose exec backup backup.sh` makes one now, and `docker compose exec backup rclone lsf "$BACKUP_REMOTE/daily"` lists what is off the machine.

### Restoring

```bash
./scripts/restore-backup.sh holdem-2026-12-09T0330Z.dump.age holdem-backup-key.txt
```

It stops both backends, empties the database and loads the backup in one transaction (if anything fails, the database is left as it was; nothing is decrypted to disk), then starts the backends again. The script's header shows how to fetch a backup from off the machine first. CI runs this as a drill on every stack change: a backup, a change to the database, a restore, and a check that the data is back.

## Restarts

Every long-running service restarts on its own (see [Services](#services)). One that keeps restarting, or is killed for memory, raises an [alert](alerts.md#container-restarting).
