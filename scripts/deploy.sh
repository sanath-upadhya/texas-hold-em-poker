#!/bin/bash
# Deploys a released version on the production server. Run from the repository checkout on the
# server (for example /opt/holdem):
#
#   ./scripts/deploy.sh               the newest release (the highest version tag, like v1.4.0)
#   ./scripts/deploy.sh v1.3.0        a given release (also how to go back to an earlier one)
#   ./scripts/deploy.sh <commit>      a commit with released images: a release's commit, or one of
#                                     the sha-<7> builds from before releases came from tags
#
# A release is a version tag vMAJOR.MINOR.PATCH on master; pushing it makes the "Release images"
# workflow build its images (docs/operations.md, "Releases"). Merges to master alone aren't released.
#
# Settings come from /etc/holdem/holdem.env (or HOLDEM_ENV_FILE): MAIL_HOST, BACKUP_REMOTE,
# BACKUP_AGE_RECIPIENT and the other variables listed at the top of docker-compose.prod.yml.
# They're settings, not secrets; secrets stay in OpenBao, /etc/holdem/rclone.conf,
# /etc/holdem/mail/smtp-password and /etc/holdem/alerts/telegram-bot-token.
#
# Steps:
#   1. Check out the release's commit (the compose files and infra/ configs come from the checkout;
#      the app itself from the images the "Release images" workflow pushed), then go on with that
#      commit's copy of this script.
#   2. Pull its images. A version without images stops here: its "Release images" run failed or
#      hasn't finished.
#   3. Back up the database (before any migration runs), if the backup service is running.
#   4. Start or update OpenBao, Postgres, Valkey and the log and metrics services (OpenBao only if it
#      runs here: with docker-compose.openbao-external.yml in COMPOSE_FILE it's server-edge's).
#   5. Replace backend, wait until it's healthy, then backend-2, then the frontend. A stopping
#      backend lets running hands finish and hands its tables to the other one, and nginx sends
#      requests to whichever is up, so players stay connected.
#
# HTTPS isn't part of this deploy: Caddy has its own repo (sanath-upadhya/server-edge, deployed from
# /opt/server-edge), and forwards to the frontend on 127.0.0.1:3000 whatever version runs here.
#
# Each deploy is recorded in the database (deploys) with its progress, and shows in Admin › Deploy.
# One deploy at a time: a second one waits for the lock. The deploy helper
# (scripts/deploy-helper.sh) runs this script for a deploy requested in Admin › Deploy.
#
# Going back to an earlier commit only works if no migration since then has to be undone:
# database migrations only go forward. Restore a backup (scripts/restore-backup.sh) if one does.
set -euo pipefail

cd "$(dirname "$0")/.."

ENV_FILE="${HOLDEM_ENV_FILE:-/etc/holdem/holdem.env}"
if [ -f "$ENV_FILE" ]; then
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a
else
  echo "Note: $ENV_FILE not found; using the current environment." >&2
fi
export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.prod.yml}"

# With an SMTP login the key must be there too, or the backends refuse to start half-way through.
MAIL_KEY="${MAIL_SECRETS_DIR:-/etc/holdem/mail}/smtp-password"
if [ -n "${MAIL_USERNAME:-}" ] && [ ! -s "$MAIL_KEY" ]; then
  echo "MAIL_USERNAME is set but $MAIL_KEY is missing or empty: put the SMTP key there" >&2
  echo "(docs/operations.md, Email), or remove MAIL_USERNAME." >&2
  exit 1
fi

log() { echo "$(date -u +%H:%M:%S) $*"; }

# Release tags only: vMAJOR.MINOR.PATCH (not bot-model-v*, nor v1.4.0-rc1).
release_tags() { git tag -l 'v*' "$@" --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' || true; }
# The image version of a commit: its release tag, else sha-<7> (builds from before tags).
version_of() {
  local tag
  tag=$(release_tags --points-at "$1" | head -1)
  echo "${tag:-sha-$(git rev-parse --short=7 "$1")}"
}

# One deploy at a time. The deploy helper holds the lock already when it runs this script.
LOCK="${HOLDEM_DEPLOY_LOCK:-/run/lock/holdem-deploy.lock}"
if [ -z "${HOLDEM_DEPLOY_LOCKED:-}" ] && { exec 9>>"$LOCK"; } 2>/dev/null; then
  if ! flock -n 9; then
    log "Another deploy is running; waiting for it to finish ..."
    flock 9
  fi
  export HOLDEM_DEPLOY_LOCKED=1
fi

# ---- 1. The commit --------------------------------------------------------------------------
if [ -n "${HOLDEM_DEPLOY_COMMIT:-}" ]; then
  # Started again by the block below, now from the checked-out commit's own copy of this script.
  commit="$HOLDEM_DEPLOY_COMMIT"
  if [ "$(git rev-parse HEAD)" != "$commit" ]; then
    echo "The checkout moved away from $commit while deploying; run the deploy again." >&2
    exit 1
  fi
  # The tags too, if an older copy of this script started the deploy (it fetched master only).
  git fetch --quiet --force --tags origin 2>/dev/null || true
  HOLDEM_VERSION=$(version_of "$commit")
  export HOLDEM_VERSION
elif [ "${SKIP_GIT:-}" != 1 ]; then
  if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
    echo "The checkout has local changes; commit or discard them first (git status)." >&2
    exit 1
  fi
  log "Fetching ..."
  git fetch --quiet --force --tags origin master
  target="${1:-$(release_tags | head -1)}"
  [ -n "$target" ] || { echo "No release yet: push a version tag first (docs/operations.md, \"Releases\")." >&2; exit 1; }
  commit=$(git rev-parse --verify --quiet "$target^{commit}") \
    || { echo "Unknown release or commit: $target (git tag -l 'v*' lists the releases)" >&2; exit 1; }
  git checkout --quiet --detach "$commit"
  # Carry on with the deployed commit's version of this script, not the one that started: bash
  # reads a script as it runs, so the rest of this file may just have changed under it, and a
  # change to the deploy steps must apply to the deploy that brings it.
  exec env HOLDEM_DEPLOY_COMMIT="$commit" "$PWD/scripts/deploy.sh"
else
  # Tests: the checkout as it is, and HOLDEM_VERSION as given (default: this commit).
  commit=$(git rev-parse HEAD)
  export HOLDEM_VERSION="${HOLDEM_VERSION:-sha-$(git rev-parse --short=7 "$commit")}"
fi
log "Deploying $HOLDEM_VERSION: $(git log -1 --format=%s "$commit")"

# ---- The deploy's record (Admin › Deploy) ---------------------------------------------------
# Best effort: the database may not be up yet (first deploy) or be restarting (step 3); the deploy
# itself never depends on it. Step numbers and names match AdminDeploys.STEPS in the backend.
STEP_NAMES=("" "Pull the new images" "Back up the database" "Update OpenBao, Postgres, Valkey and logs"
  "Replace backend 1" "Replace backend 2" "Replace the website")
DEPLOY_ID="${HOLDEM_DEPLOY_ID:-}"
STEP=0
FAILURE=""
record() {
  [ "${HOLDEM_DEPLOY_RECORD:-1}" = 1 ] || return 0
  docker compose exec -T db psql -U holdem -d holdem -v ON_ERROR_STOP=1 -qAt "$@" 2>/dev/null
}
if [ -n "$DEPLOY_ID" ]; then
  record -v id="$DEPLOY_ID" <<'SQL' > /dev/null || true
UPDATE deploys SET status = 'RUNNING', started_at = coalesce(started_at, now()) WHERE id = :'id';
SQL
else
  # From the command line: a new row, with no admin.
  DEPLOY_ID=$(record -v version="$HOLDEM_VERSION" -v commit="$commit" <<'SQL' || true
INSERT INTO deploys (version, commit_sha, status, requested_at, started_at)
VALUES (:'version', :'commit', 'RUNNING', now(), now()) RETURNING id;
SQL
)
fi
step() {
  STEP=$1
  log "${STEP_NAMES[$1]} ..."
  [ -z "$DEPLOY_ID" ] || record -v id="$DEPLOY_ID" -v step="$1" <<'SQL' > /dev/null || true
UPDATE deploys SET step = :'step' WHERE id = :'id';
SQL
}
fail() {
  echo "$*" >&2
  FAILURE="$*"
  exit 1
}
finished() {
  local code=$?
  [ -n "$DEPLOY_ID" ] || return 0
  local status=SUCCEEDED error=""
  if [ "$code" != 0 ]; then
    status=FAILED
    error="Stopped at “${STEP_NAMES[$STEP]:-Check out the commit}”"
    [ -z "$FAILURE" ] || error="$error: $FAILURE"
    [ "$STEP" = 0 ] || [ -n "$FAILURE" ] || error="$error (exit code $code; details: journalctl -u holdem-deploy on the server, or the terminal that ran the deploy)"
  fi
  record -v id="$DEPLOY_ID" -v status="$status" -v error="${error:0:500}" <<'SQL' > /dev/null || true
UPDATE deploys SET status = :'status', finished_at = now(), error = nullif(:'error', '') WHERE id = :'id';
SQL
}
trap finished EXIT

# ---- 2. Images ------------------------------------------------------------------------------
# The services this project runs: with docker-compose.openbao-external.yml or
# docker-compose.monitoring-external.yml, OpenBao or the monitoring services are server-edge's.
ACTIVE=" $(docker compose config --services | tr '\n' ' ') "
# Grafana needs somewhere to send alerts, or it won't start (infra/grafana/start/grafana-start.sh).
case "$ACTIVE" in
  *" grafana "*)
    [ -n "${ALERT_EMAIL:-}" ] || fail "Set ALERT_EMAIL in $ENV_FILE to the address alerts are emailed to (docs/alerts.md)." ;;
esac
step 1
if ! docker compose pull --quiet backend frontend backup; then
  fail "No released images for $HOLDEM_VERSION. Only version tags are released: see the \"Release images\" workflow on GitHub (it may have failed or still be running)."
fi
# The services besides the app. Only those this project runs (ACTIVE, above): naming one that's
# server-edge's here would start this project's copy anyway.
INFRA=()
for svc in openbao db valkey loki alloy victoriametrics postgres-exporter grafana; do
  case "$ACTIVE" in *" $svc "*) INFRA+=("$svc") ;; esac
done
docker compose pull --quiet "${INFRA[@]}" \
  || log "Warning: could not pull the other images; using the ones already here."

# ---- 3. Backup ------------------------------------------------------------------------------
step 2
if [ -n "$(docker compose ps --status running --quiet backup 2>/dev/null)" ]; then
  docker compose exec -T backup backup.sh || fail "The database backup failed, so nothing was changed."
else
  log "No backup service running yet (first deploy?): skipping the backup."
fi

# ---- 4. Everything but the app --------------------------------------------------------------
step 3
docker compose up -d --wait "${INFRA[@]}"

# ---- 5. The app, one server at a time -------------------------------------------------------
step 4
docker compose up -d --no-deps --wait backend || fail "backend didn't become healthy; backend-2 still runs the old version."
step 5
docker compose up -d --no-deps --wait backend-2 || fail "backend-2 didn't become healthy; backend runs the new version."
step 6
docker compose up -d --no-deps --wait frontend backup

log "Deployed $HOLDEM_VERSION."
docker compose ps --format 'table {{.Service}}\t{{.Image}}\t{{.Status}}'
