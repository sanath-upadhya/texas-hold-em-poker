#!/bin/sh
# Prints the environment variables a backend started outside Docker (IDE, ./mvnw -pl app spring-boot:run)
# needs to read its secrets from the local OpenBao. Nothing is written to disk.
#
# Usage (from the repository root, with "docker compose up -d db" already running):
#   eval "$(./scripts/backend-dev-env.sh)"
#   cd backend && ./mvnw -pl app spring-boot:run
set -eu
cd "$(dirname "$0")/.."

read_credential() {
  docker compose run --rm --no-deps -T --entrypoint cat openbao-init "/backend-credentials/$1" 2>/dev/null
}

ROLE_ID="$(read_credential spring.cloud.vault.app-role.role-id)" || {
  echo "echo 'OpenBao credentials not found. Run: docker compose up -d db' >&2; false"
  exit 1
}
SECRET_ID="$(read_credential spring.cloud.vault.app-role.secret-id)"

echo "export VAULT_ENABLED=true"
echo "export VAULT_URI=http://localhost:8200"
echo "export VAULT_ROLE_ID='$ROLE_ID'"
echo "export VAULT_SECRET_ID='$SECRET_ID'"
