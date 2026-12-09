#!/bin/bash
# Runs backup.sh every day at BACKUP_AT (HH:MM, UTC; default 03:30), forever. A failed backup is
# tried again an hour later. `backup-loop.sh now` makes one backup and exits
# (`docker compose run --rm --no-deps backup now`; while the service runs, `docker compose exec
# backup backup.sh` does the same).
set -uo pipefail

if [ "${1:-}" = now ]; then
  exec backup.sh
fi

AT="${BACKUP_AT:-03:30}"
log() { echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*"; }

date +%s > /backups/.started
log "Backups scheduled: at=$AT UTC remote=${BACKUP_REMOTE:-none}"
while true; do
  now=$(date +%s)
  next=$(date -u -d "today $AT" +%s)
  [ "$next" -le "$now" ] && next=$(date -u -d "tomorrow $AT" +%s)
  sleep $(( next - now ))
  until backup.sh; do
    log "Backup failed, trying again in an hour"
    sleep 3600
  done
done
