#!/usr/bin/env bash
# Prints a short-lived OpenBao token (10 min, renewable to 30) for looking at the app's secrets
# in the OpenBao UI (http://localhost:8200, method "Token") or with the bao CLI.
#
# It is openbao-init's own limited login ("holdem-init" policy): it can read secret/holdem and
# secret/grafana and issue the backend's login, nothing else. No root token is kept; see
# docs/operations.md (OpenBao keys) for changes that need one.
#
#   ./scripts/openbao-token.sh
#   (production: COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml and HOLDEM_VERSION set,
#    run as root so the keys folder can be read)
set -euo pipefail
cd "$(dirname "$0")/.."

docker compose run --rm --no-deps -T --entrypoint sh openbao-init -c \
  'bao write -field=token auth/approle/login role_id="$(cat /bootstrap/init-role-id)" secret_id="$(cat /bootstrap/init-secret-id)"'
echo
