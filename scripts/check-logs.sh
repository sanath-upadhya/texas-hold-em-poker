#!/bin/sh
# Checks that the running stack's logs reach Loki and that Grafana can search them.
# Run after `docker compose up` and after using the app at least once (CI registers a user first):
#
#   ./scripts/check-logs.sh                    # every service has logs in Loki
#   ./scripts/check-logs.sh ci_user            # ... and the backend logged that user's sign-up and login
#
# Needs curl. Exits non-zero with a message on the first check that fails.
set -eu

LOKI="${LOKI_URL:-http://localhost:3100}"
GRAFANA="${GRAFANA_URL:-http://localhost:3001}"
USERNAME="${1:-}"
WAIT_SECONDS="${WAIT_SECONDS:-60}"

fail() { echo "FAIL: $*" >&2; exit 1; }

# Prints the number of log lines matching a LogQL query in the last hour.
count() {
  curl -fsS -G "$LOKI/loki/api/v1/query_range" \
    --data-urlencode "query=$1" --data-urlencode "since=1h" --data-urlencode "limit=1000" |
    grep -o '"values":\[\[[^]]*\]' | wc -l | tr -d ' '
}

# Waits until a query finds at least one line (shipping takes a few seconds).
expect() {
  description="$1"; query="$2"
  waited=0
  while :; do
    n=$(count "$query" 2>/dev/null || echo 0)
    if [ "$n" -gt 0 ]; then
      echo "ok   $description"
      return
    fi
    [ "$waited" -ge "$WAIT_SECONDS" ] && fail "$description: nothing in Loki for $query after ${WAIT_SECONDS}s"
    sleep 2; waited=$((waited + 2))
  done
}

# Loki reports ready about 15 seconds after it starts.
waited=0
until curl -fsS "$LOKI/ready" 2>/dev/null | grep -q ready; do
  [ "$waited" -ge "$WAIT_SECONDS" ] && fail "Loki is not ready at $LOKI after ${WAIT_SECONDS}s"
  sleep 2; waited=$((waited + 2))
done
echo "ok   Loki is ready"

for service in openbao openbao-init db mailpit backend backend-2 valkey frontend loki alloy grafana; do
  expect "logs from $service" "{service=\"$service\"}"
done

expect "backend lines carry a level label" '{service="backend", level="INFO"}'
expect "backend request log" '{service="backend"} |= "holdem.requests"'
expect "nginx access log" '{service="frontend"} |~ "\"(GET|POST) /"'

if [ -n "$USERNAME" ]; then
  expect "sign-up of $USERNAME" "{service=~\"backend.*\"} |= \"Account created: user=$USERNAME \""
  expect "login of $USERNAME" "{service=~\"backend.*\"} |= \"Login: user=$USERNAME\""
  expect "request id kept as metadata" "{service=~\"backend.*\"} | request_id != \"\" |= \"Login: user=$USERNAME\""
fi

# Grafana: healthy, Loki data source provisioned and working, dashboard provisioned.
curl -fsS "$GRAFANA/api/health" | grep -q '"database": *"ok"' || fail "Grafana is not healthy at $GRAFANA"
echo "ok   Grafana is healthy"
if [ -n "${GRAFANA_PASSWORD:-}" ]; then
  auth="admin:$GRAFANA_PASSWORD"
  curl -fsS -u "$auth" "$GRAFANA/api/datasources/uid/loki/health" | grep -q '"status": *"OK"' ||
    fail "Grafana's Loki data source is not working"
  echo "ok   Grafana's Loki data source works"
  curl -fsS -u "$auth" "$GRAFANA/api/dashboards/uid/holdem-logs" | grep -q "Hold'em logs" ||
    fail "the Hold'em logs dashboard is missing"
  echo "ok   Hold'em logs dashboard is provisioned"
else
  echo "skip Grafana data source and dashboard checks (set GRAFANA_PASSWORD to run them)"
fi

echo "All log checks passed."
