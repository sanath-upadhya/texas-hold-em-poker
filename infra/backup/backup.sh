#!/bin/bash
# One database backup: pg_dump (custom format) encrypted with age, kept in /backups and, when
# BACKUP_REMOTE is set, copied off the machine with rclone.
#
#   BACKUP_AGE_RECIPIENT   age public key ("age1..."), required. Its private key stays off this
#                          machine: without it nobody, this server included, can read a backup.
#   BACKUP_REMOTE          rclone destination, e.g. storagebox:holdem or s3:my-bucket/holdem.
#                          Empty: local copies only. A plain path also works (tests).
#   RCLONE_CONFIG          rclone's config file with the destination's credentials.
#   BACKUP_KEEP_LOCAL      copies kept in /backups (default 3)
#   BACKUP_KEEP_DAILY / _WEEKLY / _MONTHLY   copies kept off the machine (default 7 / 4 / 6)
#   HEALTHCHECKS_BACKUP_URL  Healthchecks.io ping URL: pinged when a backup is done, and its /fail
#                          when one fails, so a missed or failed backup is noticed even if this
#                          server is down. Empty: no ping.
#
# Off the machine, every backup goes to daily/, Sunday's also to weekly/ and the 1st of the
# month's also to monthly/; each folder keeps its newest N.
set -euo pipefail

: "${BACKUP_AGE_RECIPIENT:?Set BACKUP_AGE_RECIPIENT to the age public key backups are encrypted to}"
REMOTE="${BACKUP_REMOTE:-}"
KEEP_LOCAL="${BACKUP_KEEP_LOCAL:-3}"
DIR=/backups
DB_HOST="${DB_HOST:-db}"
DB_NAME="${DB_NAME:-holdem}"
DB_USER="${DB_USER:-holdem}"
# Without a config file (plain-path destinations), keep rclone from warning about the missing one.
export RCLONE_CONFIG="${RCLONE_CONFIG:-/dev/null}"

log() { echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*"; }

# Tells Healthchecks.io how it went; never fails the backup itself.
hc_ping() {
  [ -n "${HEALTHCHECKS_BACKUP_URL:-}" ] || return 0
  curl -fsS -m 10 --retry 3 -o /dev/null "${HEALTHCHECKS_BACKUP_URL%/}$1" \
    || log "Backup ping to Healthchecks.io failed"
}

stamp=$(date -u +%Y-%m-%dT%H%MZ)
name="holdem-$stamp.dump.age"
tmp="$DIR/.$name.partial"
finished=0
on_exit() {
  rm -f "$tmp"
  [ "$finished" = 1 ] || hc_ping /fail
}
trap on_exit EXIT

started=$(date +%s)
PGPASSWORD="$(cat /run/secrets/db/postgres-password)" \
  pg_dump -h "$DB_HOST" -U "$DB_USER" -d "$DB_NAME" -Fc --no-owner \
  | age -r "$BACKUP_AGE_RECIPIENT" > "$tmp"
mv "$tmp" "$DIR/$name"
size=$(stat -c %s "$DIR/$name")
log "Backup written: file=$name bytes=$size seconds=$(( $(date +%s) - started ))"

# Backup file names from stdin (anything else ignored), newest first, past the newest N.
older_than_newest() { { grep -E '^holdem-.*\.dump\.age$' || true; } | sort -r | tail -n +"$(( $1 + 1 ))"; }

ls -1 "$DIR" | older_than_newest "$KEEP_LOCAL" \
  | while read -r old; do rm -f "$DIR/$old"; log "Local backup removed: file=$old"; done

if [ -n "$REMOTE" ]; then
  folders="daily"
  [ "$(date -u +%u)" = 7 ] && folders="$folders weekly"
  [ "$(date -u +%d)" = 01 ] && folders="$folders monthly"
  for folder in $folders; do
    rclone copyto "$DIR/$name" "$REMOTE/$folder/$name"
    log "Backup copied off the machine: file=$name to=$folder"
  done
  for folder in daily weekly monthly; do
    case $folder in
      daily) keep="${BACKUP_KEEP_DAILY:-7}" ;;
      weekly) keep="${BACKUP_KEEP_WEEKLY:-4}" ;;
      monthly) keep="${BACKUP_KEEP_MONTHLY:-6}" ;;
    esac
    { rclone lsf --files-only "$REMOTE/$folder" 2>/dev/null || true; } \
      | older_than_newest "$keep" \
      | while read -r old; do
          rclone deletefile "$REMOTE/$folder/$old"
          log "Old backup removed off the machine: file=$old from=$folder"
        done
  done
fi

date +%s > "$DIR/.last-success"
finished=1
log "Backup done: file=$name"
hc_ping ""
