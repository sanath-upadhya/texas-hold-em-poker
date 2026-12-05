#!/bin/sh
# Gives an account a role, until there is an admin console. Run from the repo root on the machine
# that runs the stack (docker compose up):
#
#   ./scripts/set-role.sh <username or email> admin|analytics|player
#
# player:    plays poker (every new account)
# analytics: also sees the Analytics tab (sign-ups, active players, hands played)
# admin:     everything analytics can, plus admin pages as they arrive
#
# The change applies on the person's next request; they don't need to log out. Deleted accounts
# can't be changed. Prints the account's old and new role. Exits non-zero if nothing matched.
set -eu

usage() { echo "Usage: $0 <username or email> admin|analytics|player" >&2; exit 2; }
[ $# -eq 2 ] || usage
who="$1"
case "$2" in
  admin|ADMIN) role=ADMIN ;;
  analytics|ANALYTICS) role=ANALYTICS ;;
  player|PLAYER) role=PLAYER ;;
  *) usage ;;
esac

# psql variables (:'who') are quoted by psql, so the name can't change the SQL.
out=$(docker compose exec -T db psql -U holdem -d holdem -v ON_ERROR_STOP=1 -At \
  -v who="$who" -v role="$role" <<'SQL'
WITH target AS (
    SELECT id, username, role AS old_role FROM users
    WHERE deleted_at IS NULL AND (lower(username) = lower(:'who') OR lower(email) = lower(:'who'))
), changed AS (
    UPDATE users u SET role = :'role', updated_at = now()
    FROM target t WHERE u.id = t.id
    RETURNING u.id
)
SELECT t.username || ': ' || t.old_role || ' -> ' || :'role' FROM target t JOIN changed c ON c.id = t.id;
SQL
)

if [ -z "$out" ]; then
  echo "No live account with username or email '$who'." >&2
  exit 1
fi
echo "$out"
