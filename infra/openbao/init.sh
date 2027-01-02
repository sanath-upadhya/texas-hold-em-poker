#!/bin/sh
# One-shot setup for the local OpenBao server, run by the "openbao-init" Compose service.
# Safe to run repeatedly: existing secrets are kept, and the backend gets a fresh login credential.
#
#   First run:  initialise OpenBao, generate random secrets, create the policies and AppRoles,
#               then revoke the root token (it is never kept)
#   Every run:  unseal OpenBao, log in with the limited "holdem-init" AppRole, (re)write the
#               backend credential and the Postgres and Grafana password files
#
# OPENBAO_EXTERNAL=true (docker-compose.openbao-external.yml): OpenBao is server-edge's. This
# script then never initialises it, and unseals it only with a key still in /bootstrap; otherwise it
# waits up to 90s for server-edge to unseal it.
#
# Volumes (never inside the repository):
#   /bootstrap            unseal key + holdem-init login       (only this container mounts it;
#                         in production a root-only host folder, see docker-compose.prod.yml)
#   /backend-credentials  AppRole role-id + secret-id          (mounted read-only into backend)
#   /db-secrets           Postgres password file               (mounted read-only into db)
#   /grafana-secrets      Grafana admin password file          (mounted read-only into grafana)
#   /monitoring-secrets   password of the read-only Postgres login for metrics (postgres-exporter;
#                         db-monitor-init creates the login)
#   /mail-secrets         production only: the SMTP key, put there by hand (a root-only host
#                         folder, see docker-compose.prod.yml); copied for the backends as the
#                         property spring.mail.password, and for Grafana's alert emails
#   /alert-secrets        production only: the Telegram bot token for alerts, put there by hand
#                         (a root-only host folder); copied for Grafana
set -eu

export BAO_ADDR="${BAO_ADDR:-http://openbao:8200}"
BOOTSTRAP=/bootstrap
CREDS=/backend-credentials
DB_SECRETS=/db-secrets
GRAFANA_SECRETS=/grafana-secrets
MONITORING_SECRETS=/monitoring-secrets
ROLE=holdem-backend
INIT_ROLE=holdem-init
BACKEND_UID=10001   # user in backend/Dockerfile
POSTGRES_UID=999    # user in the postgres image
GRAFANA_UID=472     # user in the grafana image
EXPORTER_UID=65534  # user (nobody) in the postgres-exporter image

umask 077

random_secret() {
  head -c 32 /dev/urandom | base64 | tr -d '\n'
}

echo "Waiting for OpenBao at $BAO_ADDR ..."
# 'bao status' exits 0 when unsealed, 2 when sealed, 1 when unreachable.
attempts=0
until bao status >/dev/null 2>&1 || [ $? -eq 2 ]; do
  attempts=$((attempts + 1))
  if [ "$attempts" -ge 60 ]; then
    echo "ERROR: OpenBao did not respond within 60s. Check: docker compose logs openbao" >&2
    exit 1
  fi
  sleep 1
done

chmod 700 "$BOOTSTRAP"

if bao status 2>/dev/null | grep -Eq '^Initialized[[:space:]]+false'; then
  if [ "${OPENBAO_EXTERNAL:-}" = true ]; then
    # docker-compose.openbao-external.yml: the shared OpenBao in server-edge. An empty one means
    # its data volume is missing; a new OpenBao from here would have none of the app's secrets.
    echo "ERROR: the shared OpenBao at $BAO_ADDR isn't initialised. It's set up in server-edge," >&2
    echo "never from here: check its data volume (docs/operations.md, OpenBao in server-edge)." >&2
    exit 1
  fi
  echo "Initialising OpenBao (first run) ..."
  bao operator init -key-shares=1 -key-threshold=1 > /tmp/init.out
  awk '/^Unseal Key 1:/ {print $NF}' /tmp/init.out > "$BOOTSTRAP/unseal-key"
  # Kept only until this run finishes, so a first run that fails half-way can be run again.
  awk '/^Initial Root Token:/ {print $NF}' /tmp/init.out > "$BOOTSTRAP/root-token"
  rm -f /tmp/init.out
fi

sealed() { bao status 2>/dev/null | grep -Eq '^Sealed[[:space:]]+true'; }

if [ "${OPENBAO_EXTERNAL:-}" = true ]; then
  # The shared OpenBao is unsealed by server-edge (openbao-unseal.timer, every minute). Use the
  # unseal key here only if it's still in this folder; otherwise wait for server-edge.
  if sealed && [ -s "$BOOTSTRAP/unseal-key" ]; then
    echo "Unsealing ..."
    bao operator unseal "$(cat "$BOOTSTRAP/unseal-key")" >/dev/null
  fi
  attempts=0
  while sealed; do
    attempts=$((attempts + 1))
    if [ "$attempts" -ge 90 ]; then
      echo "ERROR: the shared OpenBao is still sealed after 90s. Check server-edge's" >&2
      echo "openbao-unseal timer: journalctl -u openbao-unseal -n 20" >&2
      exit 1
    fi
    [ "$attempts" -eq 1 ] && echo "Waiting for server-edge to unseal OpenBao ..."
    sleep 1
  done
else
  if [ ! -s "$BOOTSTRAP/unseal-key" ]; then
    echo "ERROR: OpenBao is initialised but $BOOTSTRAP/unseal-key is missing." >&2
    echo "Put the unseal key there (see docs/operations.md, OpenBao keys)." >&2
    exit 1
  fi

  if sealed; then
    echo "Unsealing ..."
    bao operator unseal "$(cat "$BOOTSTRAP/unseal-key")" >/dev/null
  fi
fi

if [ -s "$BOOTSTRAP/root-token" ]; then
  # First run, or a stack set up before the root token was given up: set up everything that
  # needs root once, then revoke the root token at the end.
  BAO_TOKEN="$(cat "$BOOTSTRAP/root-token")"
  export BAO_TOKEN
  echo "Setting up policies and AppRoles with the root token (once) ..."

  if ! bao secrets list | grep -q '^secret/'; then
    bao secrets enable -path=secret kv-v2 >/dev/null
  fi
  if ! bao auth list | grep -q '^approle/'; then
    bao auth enable approle >/dev/null
  fi

  # The backend: read-only on its own secrets.
  bao policy write "$ROLE" /policies/holdem-backend.hcl >/dev/null
  bao write "auth/approle/role/$ROLE" \
    token_policies="$ROLE" token_ttl=1h token_max_ttl=24h secret_id_ttl=720h >/dev/null

  # This script from now on: secrets and the backend's login, nothing else.
  bao policy write "$INIT_ROLE" /policies/holdem-init.hcl >/dev/null
  bao write "auth/approle/role/$INIT_ROLE" \
    token_policies="$INIT_ROLE" token_ttl=10m token_max_ttl=30m secret_id_ttl=0 >/dev/null
  for accessor in $(bao list -format=table "auth/approle/role/$INIT_ROLE/secret-id" 2>/dev/null | tail -n +3); do
    bao write "auth/approle/role/$INIT_ROLE/secret-id-accessor/destroy" secret_id_accessor="$accessor" >/dev/null
  done
  bao read -field=role_id "auth/approle/role/$INIT_ROLE/role-id" > "$BOOTSTRAP/init-role-id"
  bao write -f -field=secret_id "auth/approle/role/$INIT_ROLE/secret-id" > "$BOOTSTRAP/init-secret-id"
  ROOT_RUN=1
elif [ -s "$BOOTSTRAP/init-role-id" ] && [ -s "$BOOTSTRAP/init-secret-id" ]; then
  BAO_TOKEN="$(bao write -field=token auth/approle/login \
    role_id="$(cat "$BOOTSTRAP/init-role-id")" secret_id="$(cat "$BOOTSTRAP/init-secret-id")")"
  export BAO_TOKEN
  ROOT_RUN=0
else
  echo "ERROR: no OpenBao login in $BOOTSTRAP (init-role-id and init-secret-id are missing)." >&2
  echo "See docs/operations.md, OpenBao keys." >&2
  exit 1
fi

# Application secrets: generated once, then kept. Keys are Spring property names.
if ! bao kv get secret/holdem >/dev/null 2>&1; then
  echo "Generating application secrets ..."
  bao kv put secret/holdem \
    app.auth.jwt-secret="$(random_secret)" \
    spring.datasource.password="$(random_secret)" >/dev/null
fi

# Postgres reads its password from this file when its data volume is first created.
bao kv get -field=spring.datasource.password secret/holdem > "$DB_SECRETS/postgres-password"
chown "$POSTGRES_UID" "$DB_SECRETS/postgres-password"
chmod 400 "$DB_SECRETS/postgres-password"

# Grafana admin login (user "admin"). Kept apart from secret/holdem, which the backend can read.
if ! bao kv get secret/grafana >/dev/null 2>&1; then
  echo "Generating the Grafana admin password ..."
  bao kv put secret/grafana admin-password="$(random_secret | tr -d '/+=' | cut -c1-24)" >/dev/null
fi
bao kv get -field=admin-password secret/grafana > "$GRAFANA_SECRETS/admin-password"
chown "$GRAFANA_UID" "$GRAFANA_SECRETS/admin-password"
chmod 400 "$GRAFANA_SECRETS/admin-password"

# Read-only Postgres login for metrics (role holdem_monitor, pg_monitor only; db-monitor-init
# creates it, postgres-exporter uses it). Its password is derived from the database password rather than stored: it stays
# the same on every run, and nothing new is needed in OpenBao (this script's policy can't add
# secrets to an existing stack). Knowing it doesn't reveal the database password.
if [ -d "$MONITORING_SECRETS" ]; then
  MONITOR_PASSWORD="$(printf 'holdem-monitor:%s' "$(cat "$DB_SECRETS/postgres-password")" | sha256sum | cut -c1-48)"
  printf '%s' "$MONITOR_PASSWORD" > "$MONITORING_SECRETS/postgres-monitor-password"
  chown "$EXPORTER_UID" "$MONITORING_SECRETS/postgres-monitor-password"
  chmod 400 "$MONITORING_SECRETS/postgres-monitor-password"
fi

# Backend login: a fresh secret-id for its read-only AppRole.
# Revoke previously issued secret-ids, then issue a new one.
for accessor in $(bao list -format=table "auth/approle/role/$ROLE/secret-id" 2>/dev/null | tail -n +3); do
  bao write "auth/approle/role/$ROLE/secret-id-accessor/destroy" secret_id_accessor="$accessor" >/dev/null
done
bao read -field=role_id "auth/approle/role/$ROLE/role-id" > "$CREDS/spring.cloud.vault.app-role.role-id"
bao write -f -field=secret_id "auth/approle/role/$ROLE/secret-id" > "$CREDS/spring.cloud.vault.app-role.secret-id"
chown "$BACKEND_UID" "$CREDS"/spring.cloud.vault.app-role.*
chmod 400 "$CREDS"/spring.cloud.vault.app-role.*

# The SMTP key (production): issued by the mail provider, so it's kept in a root-only file on the
# host rather than generated here. Handed to the backends next to their OpenBao login, which they
# read as one property per file. No file (local stack, or Mailpit on the server): no password.
if [ -s /mail-secrets/smtp-password ]; then
  tr -d '\r\n' < /mail-secrets/smtp-password > "$CREDS/spring.mail.password"
  chown "$BACKEND_UID" "$CREDS/spring.mail.password"
  chmod 400 "$CREDS/spring.mail.password"
  echo "SMTP password handed to the backends."
else
  rm -f "$CREDS/spring.mail.password"
fi

# Grafana sends alert emails through the same SMTP server, and urgent alerts to Telegram when a bot
# token is set up (infra/grafana/start/grafana-start.sh). Both files are optional.
copy_for_grafana() {
  if [ -s "$1" ]; then
    tr -d '\r\n' < "$1" > "$GRAFANA_SECRETS/$2"
    chown "$GRAFANA_UID" "$GRAFANA_SECRETS/$2"
    chmod 400 "$GRAFANA_SECRETS/$2"
  else
    rm -f "$GRAFANA_SECRETS/$2"
  fi
}
copy_for_grafana /mail-secrets/smtp-password smtp-password
copy_for_grafana /alert-secrets/telegram-bot-token telegram-bot-token

# Give the token up: the root token for good, the holdem-init one until the next run.
bao token revoke -self >/dev/null
if [ "$ROOT_RUN" -eq 1 ]; then
  rm -f "$BOOTSTRAP/root-token"
  echo "Root token revoked; it is not stored anywhere."
fi

echo "OpenBao ready."
