#!/bin/bash
# Checks that metrics reach VictoriaMetrics from every source Alloy collects (infra/alloy/config.alloy)
# and that Grafana can read them. Run after `docker compose up` (also on the server, where
# VictoriaMetrics publishes no port: the queries run inside its container).
#
#   ./scripts/check-metrics.sh                         # every job reports, and the checks pass
#   GRAFANA_PASSWORD=... ./scripts/check-metrics.sh    # ... and Grafana's Metrics data source works
#
# SKIP_SITE=1 skips the site and backend checks (when the app isn't running), SKIP_CONTAINERS=1 the
# container checks (where cAdvisor can't see the host's cgroups, e.g. Docker inside a container). Exits non-zero with a message
# on the first check that fails. Needs docker compose and curl.
set -euo pipefail

GRAFANA="${GRAFANA_URL:-http://localhost:3001}"
WAIT_SECONDS="${WAIT_SECONDS:-120}"

fail() { echo "FAIL: $*" >&2; exit 1; }

# What cAdvisor sees, for when the container checks fail: the stored series per service and a few
# raw lines straight from Alloy's exporter.
show_containers() {
  echo "Container series stored, by service:" >&2
  docker compose exec -T victoriametrics wget -qO- \
    "http://127.0.0.1:8428/api/v1/query?query=$(printf '%s' 'count by (service, name) (container_memory_working_set_bytes)' | jq -sRr @uri)" |
    jq -c '.data.result[].metric' >&2 || true
  echo "Raw from cAdvisor:" >&2
  docker compose exec -T victoriametrics wget -qO- \
    http://alloy:12345/api/v0/component/prometheus.exporter.cadvisor.containers/metrics |
    grep '^container_memory_working_set_bytes' | head -5 >&2 || true
}

# Prints the number of series a PromQL query returns right now.
count() {
  docker compose exec -T victoriametrics wget -qO- \
    "http://127.0.0.1:8428/api/v1/query?query=$(printf '%s' "$1" | jq -sRr @uri)" |
    jq '.data.result | length'
}

# Waits until a query returns at least one series (Alloy scrapes every 30 to 60 s).
expect() {
  description="$1"; query="$2"
  waited=0
  while :; do
    n=$(count "$query" 2>/dev/null || echo 0)
    if [ "${n:-0}" -gt 0 ]; then
      echo "ok: $description"
      return
    fi
    if [ "$waited" -ge "$WAIT_SECONDS" ]; then
      case "$query" in *job=\"containers\"*) show_containers ;; esac
      fail "$description (no series for: $query)"
    fi
    sleep 5; waited=$((waited + 5))
  done
}

command -v jq > /dev/null || fail "jq is needed"

expect "host metrics" 'node_memory_MemAvailable_bytes{job="host"}'
expect "host root file system" 'node_filesystem_size_bytes{job="host",mountpoint="/"}'
if [ -z "${SKIP_CONTAINERS:-}" ]; then
  expect "container metrics for the database" 'container_memory_working_set_bytes{job="containers",service="db"}'
  expect "container memory limits" 'container_spec_memory_limit_bytes{job="containers",service="db"} > 0'
fi
expect "Postgres is up (read-only metrics login works)" 'pg_up{job="postgres"} == 1'
expect "Valkey is up" 'redis_up{job="valkey"} == 1'
expect "OpenBao answers unsealed" 'probe_success{job="probe",probe="openbao"} == 1'
if [ -z "${SKIP_SITE:-}" ]; then
  expect "the site answers" 'probe_success{job="probe",probe="site"} == 1'
  expect "both backends report" 'count(up{job="backend"} == 1) == 2'
  expect "the backends' own metrics" 'holdem_players_seated{job="backend"}'
  expect "request timings" 'http_server_requests_seconds_count{job="backend"}'
fi
for job in alloy loki grafana victoriametrics; do
  expect "$job reports its own metrics" "up{job=\"$job\"} == 1"
done

if [ -n "${GRAFANA_PASSWORD:-}" ]; then
  curl -fsS -u "admin:$GRAFANA_PASSWORD" "$GRAFANA/api/datasources/uid/metrics/health" | grep -q '"status":"OK"' ||
    fail "Grafana can't query the Metrics data source"
  for uid in holdem-overview holdem-backend holdem-server; do
    curl -fsS -u "admin:$GRAFANA_PASSWORD" "$GRAFANA/api/dashboards/uid/$uid" > /dev/null ||
      fail "Grafana has no dashboard $uid"
  done
  echo "ok: Grafana reads the metrics and has its dashboards"
fi

echo "All metrics checks passed."
