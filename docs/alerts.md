# Alerts

Grafana watches the metrics and logs ([Operations › Metrics](operations.md#metrics)) and sends an alert when something is wrong. This page covers how alerts are set up and, for each alert, what it means and what to do. Every alert message links to its section here.

## How alerts work

- **Rules**: `infra/grafana/provisioning/alerting/rules.yaml`, checked every minute. In Grafana: **Alerting › Alert rules**, folder Hold'em (read-only there; change the file). Thresholds are a first guess, to tune after a few weeks of real traffic.
- **Levels**: each rule has a `severity` label. **Urgent** means players are affected now or soon. **Warning** means look within a day.
- **Where they go**, written at every Grafana start by `infra/grafana/start/grafana-start.sh` from the settings below:
  - Every alert is emailed to `ALERT_EMAIL`, at any hour. Urgent alerts are emailed again every 4 hours while they fire, and warnings once a day.
  - Urgent alerts also go to Telegram, except in **quiet hours** (11 PM to 7 AM New York time by default). An urgent alert still firing when quiet hours end is sent then. They repeat every 2 hours while firing.
  - When an alert clears, a "Resolved" message follows.
- **Heartbeat**: an always-firing rule that pings Healthchecks.io about every minute. If the pings stop (server down, Docker or Grafana stopped, or VictoriaMetrics down so no rule can run), Healthchecks.io tells you, from outside. This is the **Server silent** alert.
- **Site down from outside**: UptimeRobot loads `https://poker.sanathupadhya.com/health` every 5 minutes. nginx forwards `/health` to a backend's `/actuator/health` (trying the other one if the first is down), so it answers `200 {"status":"UP"}` only when a backend is up and reaches the database.
- **Backups**: `backup.sh` pings a second Healthchecks.io check after every good backup and its `/fail` address after a failed one. A missed backup is the **Backup missed** alert, also from Healthchecks.io.
- Locally, alert emails land in Mailpit (http://localhost:8025) and there's no Telegram or heartbeat.

`./scripts/check-alerts.sh` checks that every rule loads and evaluates, that the contact points and policy are there, and that a test email arrives in Mailpit. CI runs it.

### Settings

In `/etc/holdem/holdem.env` on the server (read by `scripts/deploy.sh`; a change applies on the next deploy):

| Setting | What |
|---|---|
| `ALERT_EMAIL` | Where alerts are emailed. **Required**: a deploy stops without it |
| `ALERT_EMAIL_FROM` | Sender (default `no-reply@poker.sanathupadhya.com`). Sent through the same Brevo SMTP login as the app's emails |
| `TELEGRAM_CHAT_ID` | Your chat with the alert bot. Together with the token file below; without either, urgent alerts go by email only |
| `ALERT_QUIET_HOURS` | `HH:MM-HH:MM`, default `23:00-07:00`. Empty turns quiet hours off |
| `ALERT_TIMEZONE` | Time zone of the quiet hours, default `America/New_York` |
| `HEALTHCHECKS_HEARTBEAT_URL` | Healthchecks.io ping URL for the heartbeat (check period 1 minute, grace 5 minutes) |
| `HEALTHCHECKS_BACKUP_URL` | Healthchecks.io ping URL for backups (period 1 day, grace 2 hours) |

The Telegram bot's token is a secret: it goes in `/etc/holdem/alerts/telegram-bot-token` (`ALERT_SECRETS_DIR`; folder mode 700, file 600, owner root), never in `holdem.env`. `openbao-init` copies it for Grafana, like the SMTP key.

### Setting up Telegram, Healthchecks.io and UptimeRobot

Step by step in [VPS setup, step 15](vps-setup.md#15-alerts-on-your-phone-and-checks-from-outside). To try Telegram afterwards: **Alerting › Contact points › Telegram › Test**.

### Silencing an alert

For planned work, **Alerting › Silences › New silence** with a matcher such as `alertname = Disk filling` and an end time. Silences survive restarts.

An app switched off on purpose with App controls (`sanathupadhya.com/controls/`, server-edge's `app-switch`) needs no silence: while Hold'em is off, [Site not answering](#site-not-answering), [Both backends down](#both-backends-down) and [One backend down](#one-backend-down) stay quiet, and while Churn of Ages is off, [Churn of Ages not answering](#churn-of-ages-not-answering) does. They read `app_switched_off{app="poker"}` and `{app="churn"}`, which App controls writes to `/var/lib/app-switch/metrics/app_switch.prom` and Alloy reads with its textfile collector. Postgres, Valkey, backups and monitoring keep running and keep their alerts. UptimeRobot's check from outside ([Site down from outside](#site-down-from-outside)) can't see this: pause that monitor in UptimeRobot while Hold'em is off.

## Site and services

### Site down from outside

From UptimeRobot: `/health` failed from outside. Either no backend can serve (see [Both backends down](#both-backends-down)), or the site isn't reachable at all.

- Grafana's own [Site not answering](#site-not-answering) firing too means the problem is on the server; if it isn't, look at DNS, the netcup firewall or netcup itself.
- If you can't reach the server at all, see [Server silent](#server-silent).

### Site not answering

The server's own probe of the public address (`PUBLIC_ORIGIN`) has failed for 3 minutes. Players probably can't load the site. (Not while Hold'em is switched off with App controls: see [Silencing an alert](#silencing-an-alert).)

- `docker compose ps` on the server: is `frontend` running and healthy? And Caddy, which has its own repo: `cd /opt/server-edge && docker compose ps`.
- `docker compose logs --tail 50 frontend`, and `cd /opt/server-edge && docker compose logs --tail 50 caddy`.
- If the certificate is the problem, see [Certificate expiring](#certificate-expiring).
- If everything looks fine on the server, check DNS (`dig poker.sanathupadhya.com`) and the netcup firewall.

### Churn of Ages not answering

The server's own probe of Churn of Ages' public address (`PROBE_CHURN_URL` in `/etc/holdem/holdem.env`) has failed for 3 minutes. It's another app on this server, its own Compose project `churn` in `/opt/churn` ([Operations › Other apps on this server](operations.md#other-apps-on-this-server)); Hold'em itself isn't affected unless Caddy is down too.

- `cd /opt/churn && docker compose -f docker-compose.prod.yml ps` (its `docs/hosting.md` has the settings to load first): are `web` and `server` running and healthy?
- `cd /opt/server-edge && docker compose logs --tail 50 caddy`: any errors for `churn.sanathupadhya.com`, and is its certificate in place?
- If the certificate is the problem, see [Certificate expiring](#certificate-expiring).

### Both backends down

Neither backend answers. Nobody can log in or play.

- `docker compose ps backend backend-2` and `docker compose logs --tail 100 backend`.
- If OpenBao is sealed (after a reboot), the backends can't start: see [OpenBao sealed](#openbao-sealed).
- If Postgres is down, see [Postgres down](#postgres-down).
- To start them again with the running version: `./scripts/deploy.sh <running commit>` (`git rev-parse --short HEAD`).

### One backend down

One backend has been down for 5 minutes. The other runs every table, so players carry on, but there's no spare.

- `docker compose logs --tail 100 backend-2` (or `backend`): look for the error it stopped on.
- `docker compose up -d --no-deps backend-2` to start it again; it takes some tables back within a minute.

### Postgres down

The Postgres exporter can't reach the database (or the exporter itself is down: check `docker compose ps postgres-exporter`).

- `docker compose ps db` and `docker compose logs --tail 100 db`. A full disk stops Postgres: see [Disk filling](#disk-filling).
- `docker compose up -d db`, then check the backends recover.

### Valkey down

Valkey carries moves between the two backends. Without it, tables owned by one backend can't be played from the other.

- `docker compose ps valkey`, `docker compose logs --tail 50 valkey`, then `docker compose up -d valkey`.

### OpenBao sealed

OpenBao is sealed or down. Running backends keep working for a while, but nothing can start or renew its secrets. This happens after every reboot.

- Unseal it: `./scripts/deploy.sh <running commit>` (`git rev-parse --short HEAD`). Its `openbao-init` step unseals with the key in `/etc/holdem/openbao`.

## Errors and speed

### Server errors

Over 5% of API requests answered with a 5xx error for 5 minutes (at least 5 errors).

- Grafana's **Backend internals** dashboard shows which endpoints fail; **Hold'em logs** shows the errors (`{service=~"backend.*", level="ERROR"}`).
- A recent deploy is the usual cause: go back with `./scripts/deploy.sh <previous commit>` if a migration doesn't stand in the way.

### Many error logs

The backends log over 20 ERROR lines a minute for 3 minutes.

- Open **Hold'em logs** in Grafana, or Explore with `{level="ERROR"}`, and find the repeating line.

### Tables slow

Moves wait over 500 ms for their table's thread (95th percentile) for 5 minutes. Players notice the lag.

- **Backend internals** › Wait for a table's thread and Tables per server: is one backend overloaded?
- Check CPU on **Server and containers** and GC pauses on **Backend internals**.

### Database connections running out

Requests on a backend have waited for a database connection for 2 minutes.

- **Backend internals** › Connections in use; **Server and containers** › Postgres connections.
- A slow query holding connections: `docker compose exec db psql -U holdem -c "SELECT pid, now() - query_start AS age, state, left(query, 80) FROM pg_stat_activity ORDER BY age DESC NULLS LAST LIMIT 10"`.

### Emails failing

Over 3 emails failed in 15 minutes: sign-up and password reset codes aren't arriving.

- Backend logs: `Verification email failed` warnings carry the mail server's answer.
- Brevo's **Transactional › Logs**, and whether the SMTP key expired or was deleted for not being used ([Operations › Email](operations.md#email)).

### Bot model falling back

The trained bot model fell back to the rules bot over 100 times in an hour (a move threw or took over 50 ms).

- **Admin › Bots** shows each server's model status and last error.
- Switch the bots' brain back to Tuned there if it keeps happening.

### Many invite bonuses held

Over 10 invite bonuses were held in 24 hours (sign-ups from the inviter's own address, or many invite sign-ups from one address): someone may be making accounts to farm the 2,000 chip bonus.

- **Admin › Invites** lists the held bonuses with the inviter, the new player and why. Allow the real ones, deny the rest with a reason.
- Open the inviter's player page: their invites, and whether to reset their code or lock the account.
- Turn bonuses off for everyone with `app.invites.bonus-enabled: false` if it's out of hand (invites still make friends).

### Invite code paused

A player's personal invite code brought `app.invites.code-pause-sign-ups` (20) sign-ups within a day, so its link stopped working.

- **Admin › Invites** › Paused invite codes: open the player, look at who signed up. Unpause if it's real (a streamer, a club), otherwise leave it paused or reset the code.

## Server

### Disk filling

The root disk is over 80% full (warning), over 90% (urgent), or will be full within 3 days at the last day's rate and is already over half full. The day-long window and the half-full floor keep an evening of deploys, which drops free space in steps, from looking like something writing non-stop. Postgres stops when it's full.

- `df -h /`, then `docker system df` for images and build cache (usually the bulk of it; image layers live in the containerd store, so `du /var/lib/docker` doesn't show them). For the rest: `sudo du -xh --max-depth=2 /var/lib/containerd /var/lib/docker 2>/dev/null | sort -h | tail`.
- Old images: `docker image prune -a` (removes images no container uses, including rollback versions and anything built on the server that can't be re-pulled, so check `docker images` first).
- Logs are capped per container; metrics keep 30 days (about 1 GB); backups keep 3 locally.

### Memory low

Under 10% of the server's memory is free for 10 minutes, or over 25% of swap is in use.

- **Server and containers** › Memory used shows which container grew.
- Every container has a memory limit, so the usual fix is restarting the one that grew: `docker compose up -d --force-recreate --no-deps <service>`. On the server, load the production settings first (`export COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml`, `/etc/holdem/holdem.env` and `HOLDEM_VERSION`; [Operations › Production settings](operations.md#production-settings)): a bare recreate gives the container the local settings instead — for Grafana that means Mailpit SMTP, the default local alert address and a muted heartbeat, while Grafana itself still looks healthy. Grafana's entrypoint refuses that downgrade once production alerting has run (it leaves a marker in the `grafana-data` volume), so a Grafana that exits with that message was recreated the bare way; recreate it again with the settings loaded.

### Container near its memory limit

A container has used over 90% of its memory limit for 10 minutes. At 100% it's killed.

- If it's a backend, see [Backend heap full](#backend-heap-full).
- If it grows steadily, restart it; if it's just busy, raise its limit in `docker-compose.yml`.

### Container killed for memory

A container ran out of memory and was killed. Docker restarts it, but what it was doing is lost (for a backend: its tables move to the other backend).

- `docker compose logs --tail 100 <service>` from before the kill, and raise its limit if it was simply too small.

### Container restarting

A container restarted more than twice in 15 minutes: it keeps crashing.

- `docker compose logs --tail 100 <service>` shows why it stops.
- Deploys restart each container once, so this doesn't fire for a normal deploy.

### Backend heap full

A backend's heap has been over 90% full for 10 minutes, so garbage collection can't free enough: it's about to run out of memory.

- **Backend internals** › Heap used: a steady climb is a leak; a jump after a busy period may settle.
- Restart it (its tables move to the other backend): `docker compose up -d --force-recreate --no-deps backend`.

### Postgres connections high

Over 80% of Postgres's connections are in use.

- The backends' pools are capped, so this usually means something else connected: see the `pg_stat_activity` query under [Database connections running out](#database-connections-running-out).

### Certificate expiring

The HTTPS certificate of the site, or of Churn of Ages (the alert says which), has under 14 days left (warning) or under 3 (urgent). Caddy renews both with 30 days left, so its renewals are failing.

- `cd /opt/server-edge && docker compose logs caddy | grep -i -E "error|certificate"`.
- Let's Encrypt checks over port 80: DNS must point straight at the server (Cloudflare grey cloud) and ufw must allow 80. See [Operations › HTTPS](operations.md#https).

### Backup failed

Hold'em's nightly backup (03:30 UTC) failed. It tries again every hour. (Churn of Ages' backup, which runs on the same server, has [its own alert](#churn-of-ages-backup-failed).)

- `docker compose logs --tail 50 backup`, then try one by hand: `docker compose exec backup backup.sh`.
- Usually the off-machine copy: check `/etc/holdem/rclone.conf` and the Backblaze B2 key ([Operations › Backups](operations.md#backups)).

### Churn of Ages backup failed

Churn of Ages' nightly backup (04:00 UTC) failed. It's another app on this server, its own Compose project `churn` in `/opt/churn` ([Operations › Other apps on this server](operations.md#other-apps-on-this-server)); Hold'em's own backups are the [Backup failed](#backup-failed) alert. It tries again every hour.

- `cd /opt/churn && docker compose -f docker-compose.prod.yml logs --tail 50 backup` (its `docs/hosting.md` has the settings to load first), then try one by hand: `docker compose -f docker-compose.prod.yml exec backup backup.sh`.
- It uses Hold'em's `/etc/holdem/rclone.conf` and B2 key, under its own folder (`BACKUP_REMOTE` in `/etc/churn/churn.env`): the remote's name there must match a section in that file, and the B2 key must be allowed to write that folder.

### Backup missed

From Healthchecks.io: no good backup for over a day. Same steps as [Backup failed](#backup-failed); also check the `backup` service is running at all.

## Monitoring

### Monitoring down

Either no metrics have arrived for 10 minutes (Alloy is down, and the other alerts can't see anything), or Loki, Grafana or VictoriaMetrics isn't answering.

- `docker compose ps alloy loki grafana victoriametrics` and `docker compose up -d` for the one that's down.
- If VictoriaMetrics is down, no rule runs and the heartbeat stops: [Server silent](#server-silent) follows.

### Server silent

From Healthchecks.io: Grafana's heartbeat stopped. The server is down, Docker or Grafana stopped, or VictoriaMetrics is down.

- Can you SSH in? If not, check the server in netcup's SCP (and reboot it there if needed, then unseal OpenBao: [OpenBao sealed](#openbao-sealed)).
- `docker compose ps`, then `docker compose logs --tail 50 grafana victoriametrics`.
- If Grafana is up and healthy but the pings don't resume, it may have been recreated without the production settings, which mutes the heartbeat and points alert email at the local Mailpit (`lookup mailpit: no such host` in its log). Recreate it with both compose files and `/etc/holdem/holdem.env` loaded ([Operations › Production settings](operations.md#production-settings)); the pings and the Healthchecks.io recovery mail follow within a minute or two.
