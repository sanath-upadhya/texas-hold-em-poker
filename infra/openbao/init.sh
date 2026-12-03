#!/bin/sh
# One-shot setup for the local OpenBao server, run by the "openbao-init" Compose service.
# Safe to run repeatedly: existing secrets are kept, and the backend gets a fresh login credential.
#
#   First run:  initialise OpenBao, generate random secrets, create the backend's policy and AppRole
#   Every run:  unseal OpenBao, (re)write the backend credential and the Postgres password file
#
# Volumes (never inside the repository):
#   /bootstrap            unseal key + root token          (only this container mounts it)
#   /backend-credentials  AppRole role-id + secret-id      (mounted read-only into backend)
#   /db-secrets           Postgres password file           (mounted read-only into db)
#   /grafana-secrets      Grafana admin password file      (mounted read-only into grafana)
set -eu

export BAO_ADDR="${BAO_ADDR:-http://openbao:8200}"
BOOTSTRAP=/bootstrap
CREDS=/backend-credentials
DB_SECRETS=/db-secrets
GRAFANA_SECRETS=/grafana-secrets
ROLE=holdem-backend
BACKEND_UID=10001   # user in backend/Dockerfile
POSTGRES_UID=999    # user in the postgres image
GRAFANA_UID=472     # user in the grafana image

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

if bao status 2>/dev/null | grep -Eq '^Initialized[[:space:]]+false'; then
  echo "Initialising OpenBao (first run) ..."
  bao operator init -key-shares=1 -key-threshold=1 > /tmp/init.out
  awk '/^Unseal Key 1:/ {print $NF}' /tmp/init.out > "$BOOTSTRAP/unseal-key"
  awk '/^Initial Root Token:/ {print $NF}' /tmp/init.out > "$BOOTSTRAP/root-token"
  rm -f /tmp/init.out
fi

if bao status 2>/dev/null | grep -Eq '^Sealed[[:space:]]+true'; then
  echo "Unsealing ..."
  bao operator unseal "$(cat "$BOOTSTRAP/unseal-key")" >/dev/null
fi

BAO_TOKEN="$(cat "$BOOTSTRAP/root-token")"
export BAO_TOKEN

# KV v2 secrets engine at secret/
if ! bao secrets list | grep -q '^secret/'; then
  bao secrets enable -path=secret kv-v2 >/dev/null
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

# Backend login: AppRole bound to a read-only policy.
bao policy write "$ROLE" /policies/holdem-backend.hcl >/dev/null
if ! bao auth list | grep -q '^approle/'; then
  bao auth enable approle >/dev/null
fi
bao write "auth/approle/role/$ROLE" \
  token_policies="$ROLE" token_ttl=1h token_max_ttl=24h secret_id_ttl=720h >/dev/null

# Revoke previously issued secret-ids, then issue a new one.
for accessor in $(bao list -format=table "auth/approle/role/$ROLE/secret-id" 2>/dev/null | tail -n +3); do
  bao write "auth/approle/role/$ROLE/secret-id-accessor/destroy" secret_id_accessor="$accessor" >/dev/null
done
bao read -field=role_id "auth/approle/role/$ROLE/role-id" > "$CREDS/spring.cloud.vault.app-role.role-id"
bao write -f -field=secret_id "auth/approle/role/$ROLE/secret-id" > "$CREDS/spring.cloud.vault.app-role.secret-id"
chown "$BACKEND_UID" "$CREDS"/spring.cloud.vault.app-role.*
chmod 400 "$CREDS"/spring.cloud.vault.app-role.*

echo "OpenBao ready."
