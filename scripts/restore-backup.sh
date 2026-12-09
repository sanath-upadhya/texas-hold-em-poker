#!/bin/sh
# Replaces the database with a backup made by the backup service (infra/backup/backup.sh). Run
# from the repo root on the machine that runs the stack, with the same COMPOSE_FILE as the stack
# (in production: export COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml):
#
#   ./scripts/restore-backup.sh <holdem-....dump.age> <age identity file> [--yes]
#
# The identity file is the age private key the backups were encrypted to (kept off the server;
# copy it over for the restore and delete it afterwards). Every change since the backup is lost.
#
# What it does: stops both backends, then in one transaction empties the database and loads the
# backup (if anything fails, the database is left as it was), then starts the backends again.
# Nothing is decrypted to disk. Secrets in OpenBao aren't part of a backup and don't need to be:
# on a new server OpenBao makes new ones, and the only effect is that everyone signs in again.
#
# To fetch a backup from off the machine first:
#   docker compose run --rm --no-deps --entrypoint rclone backup lsf "$BACKUP_REMOTE/daily"
#   docker compose run --rm --no-deps --entrypoint rclone backup copy "$BACKUP_REMOTE/daily/<file>" /backups
#   docker compose run --rm --no-deps --entrypoint cat backup /backups/<file> > <file>
set -eu

usage() { echo "Usage: $0 <backup .dump.age file> <age identity file> [--yes]" >&2; exit 2; }
[ $# -ge 2 ] && [ $# -le 3 ] || usage
backup="$1"
identity="$2"
[ "${3:-}" = "" ] || [ "${3:-}" = "--yes" ] || usage
[ -f "$backup" ] || { echo "No such backup file: $backup" >&2; exit 1; }
[ -f "$identity" ] || { echo "No such identity file: $identity" >&2; exit 1; }
identity_abs=$(cd "$(dirname "$identity")" && pwd)/$(basename "$identity")

if [ "${3:-}" != "--yes" ]; then
  echo "This replaces the whole database with $(basename "$backup")."
  echo "Every change made since that backup will be lost. Players at tables are cut off."
  printf 'Type RESTORE to go on: '
  read -r answer
  [ "$answer" = RESTORE ] || { echo "Nothing changed."; exit 1; }
fi

echo "Stopping the backends ..."
docker compose stop backend backend-2

echo "Restoring ..."
# age + pg_restore run in the backup image (no tools needed on this machine); pg_restore turns the
# dump into SQL, which psql runs in the database container as a single transaction.
if ! {
  echo 'SET client_min_messages = warning;'
  echo 'DROP SCHEMA public CASCADE;'
  echo 'CREATE SCHEMA public;'
  # If the backup can't be read (wrong key, damaged file), end with an error so psql rolls the
  # whole transaction back instead of committing an empty database.
  docker compose run --rm --no-deps -T -v "$identity_abs:/identity:ro" --entrypoint bash backup \
    -c 'set -o pipefail; age -d -i /identity | pg_restore --no-owner -f -' < "$backup" \
    || echo "DO \$\$ BEGIN RAISE EXCEPTION 'The backup could not be read'; END \$\$;"
} | docker compose exec -T db psql -U holdem -d holdem -q -v ON_ERROR_STOP=1 --single-transaction >/dev/null; then
  echo "Restore failed; the database is unchanged. Starting the backends again." >&2
  docker compose start backend backend-2
  exit 1
fi

echo "Starting the backends ..."
docker compose start backend backend-2
echo "Restored $(basename "$backup")."
