#!/bin/bash
# The deploy helper for Admin › Deploy. Runs on the production server, outside the app, every
# minute (systemd timer holdem-deploy.timer, infra/deploy-helper/), as root from the repository
# checkout (/opt/holdem):
#
#   1. Checks in: writes what's live, the newest release (the highest version tag, like v1.4.0,
#      whose images are all built) and the merges between them to the database (deploy_helper, deploy_changes). Admin › Deploy
#      warns when this hasn't happened for a few minutes.
#   2. Takes a deploy requested with Deploy latest (a REQUESTED row in deploys), if there is one,
#      and runs scripts/deploy.sh with its commit. deploy.sh records its own progress.
#
# The app only ever adds a REQUESTED row: it can't run anything on the server, and the newest
# release is the only thing it can ask for. Output goes to the journal: journalctl -u holdem-deploy.
set -euo pipefail

main() {
  cd "$(dirname "$0")/.."
  local repo=$PWD

  local env_file="${HOLDEM_ENV_FILE:-/etc/holdem/holdem.env}"
  if [ -f "$env_file" ]; then
    set -a
    # shellcheck disable=SC1090
    . "$env_file"
    set +a
  fi
  export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.prod.yml}"
  # Compose wants a version for the release images even to reach the database.
  export HOLDEM_VERSION="${HOLDEM_VERSION:-sha-0000000}"
  local images="${HOLDEM_IMAGES:-ghcr.io/sanath-upadhya/holdem}"
  local state="${HOLDEM_DEPLOY_STATE:-/var/lib/holdem-deploy}"
  mkdir -p "$state"

  # A deploy is running (from here or the command line): it records its own progress.
  exec 9>>"${HOLDEM_DEPLOY_LOCK:-/run/lock/holdem-deploy.lock}"
  flock -n 9 || exit 0
  export HOLDEM_DEPLOY_LOCKED=1

  if [ -z "$(docker compose ps --status running --quiet db 2>/dev/null)" ]; then
    echo "The database isn't running; nothing to do."
    exit 0
  fi

  # No deploy runs now, so a RUNNING one was cut off (the server restarted, or it was killed).
  sql <<'SQL' > /dev/null
UPDATE deploys SET status = 'FAILED', finished_at = now(),
       error = 'The deploy stopped without finishing (the server restarted or the deploy was stopped).'
WHERE status = 'RUNNING';
SQL

  git fetch --quiet --force --tags origin master || echo "Warning: git fetch failed; using what's here." >&2

  # The newest release whose images are all built. Found ones are remembered; a release whose
  # "Release images" run is still going is asked about again next time.
  local newest="" newest_tag="" t c
  for t in $(release_tags | head -10); do
    if released "$t"; then newest_tag=$t; newest=$(git rev-parse "$t^{commit}"); break; fi
  done

  # What's live: the commit the running backend's image was built from.
  local live="" cid
  cid=$(docker compose ps --quiet backend 2>/dev/null || true)
  if [ -n "$cid" ]; then
    live=$(docker inspect --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$cid" 2>/dev/null || true)
    if [ -z "$live" ]; then
      live=$(docker inspect --format '{{.Config.Image}}' "$cid" | sed -n -e 's/.*:sha-\([0-9a-f]*\)$/\1/p' -e 's/.*:\(v[0-9.]*\)$/\1/p')
    fi
    live=$(git rev-parse --verify --quiet "${live:-none}^{commit}" || true)
  fi

  local lv="" lt="" lp="" nv="" nt="" np="" nm="" changes=""
  if [ -n "$live" ]; then
    lv=$(version_of "$live")
    describe "$live"; lt=$TITLE; lp=$PR
  fi
  if [ -n "$newest" ]; then
    nv=$newest_tag
    describe "$newest"; nt=$TITLE; np=$PR
    # An annotated tag's message names the release better than its commit does.
    if [ "$(git for-each-ref --format='%(objecttype)' "refs/tags/$newest_tag")" = tag ]; then
      t=$(git for-each-ref --format='%(contents:subject)' "refs/tags/$newest_tag")
      [ -z "$t" ] || nt=$t
    fi
    # When it was released: the tag's date (an annotated tag's own, else its commit's).
    nm=$(git for-each-ref --format='%(creatordate:iso-strict)' "refs/tags/$newest_tag")
    if [ -n "$live" ] && [ "$live" != "$newest" ] && git merge-base --is-ancestor "$live" "$newest"; then
      local i=0 migration
      for c in $(git rev-list --first-parent "$live..$newest"); do
        describe "$c"
        migration=f
        git diff --quiet "$c^1" "$c" -- backend/src/main/resources/db/migration backend/app/src/main/resources/db/migration || migration=t
        # COPY text format: no tabs, newlines or backslashes in the values.
        changes+="$i	${PR:-\\N}	$(printf '%s' "$TITLE" | tr '\t\\' '  ')	$migration"$'\n'
        i=$((i + 1))
      done
    fi
  fi

  {
    cat <<'SQL'
BEGIN;
INSERT INTO deploy_helper (id, seen_at, live_version, live_title, live_pr,
                           newest_version, newest_commit, newest_title, newest_pr, newest_merged_at)
VALUES (1, now(), nullif(:'lv', ''), nullif(:'lt', ''), nullif(:'lp', '')::int,
        nullif(:'nv', ''), nullif(:'nc', ''), nullif(:'nt', ''), nullif(:'np', '')::int,
        nullif(:'nm', '')::timestamptz)
ON CONFLICT (id) DO UPDATE SET
    seen_at = EXCLUDED.seen_at, live_version = EXCLUDED.live_version, live_title = EXCLUDED.live_title,
    live_pr = EXCLUDED.live_pr, newest_version = EXCLUDED.newest_version,
    newest_commit = EXCLUDED.newest_commit, newest_title = EXCLUDED.newest_title,
    newest_pr = EXCLUDED.newest_pr, newest_merged_at = EXCLUDED.newest_merged_at;
DELETE FROM deploy_changes;
COPY deploy_changes (position, pr, title, migration) FROM STDIN;
SQL
    printf '%s' "$changes"
    printf '\\.\nCOMMIT;\n'
  } | sql -v lv="$lv" -v lt="${lt:0:300}" -v lp="$lp" -v nv="$nv" -v nc="$newest" \
          -v nt="${nt:0:300}" -v np="$np" -v nm="$nm" > /dev/null

  # A requested deploy?
  local request id commit
  request=$(sql <<'SQL'
UPDATE deploys SET status = 'RUNNING', started_at = now()
WHERE status = 'REQUESTED'
RETURNING id || ' ' || coalesce(commit_sha, '');
SQL
)
  [ -n "$request" ] || exit 0
  read -r id commit <<< "$request"
  echo "Deploy $id requested in Admin: starting $commit"

  local out code
  out=$(mktemp)
  set +e
  HOLDEM_DEPLOY_ID="$id" "$repo/scripts/deploy.sh" "$commit" 2>&1 | tee "$out"
  code=${PIPESTATUS[0]}
  set -e
  # deploy.sh records how it ended, once it got as far as its own record. If it stopped before
  # that (an unknown commit, local changes in the checkout), say so here.
  if [ "$code" != 0 ]; then
    sql -v id="$id" -v error="Stopped before it started: $(grep -v '^ *$' "$out" | tail -1 | cut -c1-400)" <<'SQL' > /dev/null || true
UPDATE deploys SET status = 'FAILED', finished_at = now(), error = :'error'
WHERE id = :'id' AND status = 'RUNNING';
SQL
  fi
  rm -f "$out"
  exit "$code"
}

sql() {
  docker compose exec -T db psql -U holdem -d holdem -v ON_ERROR_STOP=1 -qAt "$@"
}

# Release tags only: vMAJOR.MINOR.PATCH (not bot-model-v*, nor v1.4.0-rc1), newest first.
release_tags() { git tag -l 'v*' "$@" --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' || true; }

# The image version of a commit: its release tag, else sha-<7> (builds from before tags).
version_of() {
  local tag
  tag=$(release_tags --points-at "$1" | head -1)
  echo "${tag:-sha-$(git rev-parse --short=7 "$1")}"
}

# Whether the backend, frontend and backup images of a release are all on the registry.
released() {
  local tag=$1 key name
  key="$tag $(git rev-parse "$tag^{commit}")"
  if grep -qxF "$key" "$state/released-tags" 2>/dev/null; then return 0; fi
  for name in backend frontend backup; do
    docker manifest inspect "$images-$name:$tag" > /dev/null 2>&1 || return 1
  done
  echo "$key" >> "$state/released-tags"
}

# TITLE and PR of a commit: a GitHub merge's pull request title and number, else its subject.
describe() {
  local subject
  subject=$(git log -1 --format=%s "$1")
  PR=$(printf '%s' "$subject" | sed -n 's/^Merge pull request #\([0-9]*\) from .*/\1/p')
  if [ -n "$PR" ]; then
    # A merge made without the pull request's title has an empty body: grep then finds nothing
    # and fails, which (pipefail, set -e) would stop the whole check-in without a word. Such a
    # merge is named by the branch's last commit instead.
    TITLE=$(git log -1 --format=%b "$1" | { grep -v '^ *$' || true; } | head -1)
    [ -n "$TITLE" ] || TITLE=$(git log -1 --format=%s "$1^2" 2>/dev/null || true)
    TITLE=${TITLE:-$subject}
  else
    TITLE=$subject
  fi
}

# Whole script read before it runs: deploy.sh checks out another commit, which can change this file.
main "$@"; exit $?
