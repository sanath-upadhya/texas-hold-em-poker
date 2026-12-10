#!/bin/sh
# One-shot, run by the "db-monitor-init" Compose service on every start: creates (or updates) the
# read-only Postgres login the metrics collector (Alloy) uses. The role only gets pg_monitor:
# server statistics and settings, no table data. Its password comes from openbao-init
# (/monitoring-secrets), derived from the database password.
set -eu

export PGHOST=db PGUSER=holdem PGDATABASE=holdem PGOPTIONS='-c client_min_messages=warning'
PGPASSWORD="$(cat /run/secrets/db/postgres-password)"
export PGPASSWORD
MONITOR_PASSWORD="$(cat /monitoring-secrets/postgres-monitor-password)"

psql -v ON_ERROR_STOP=1 -q -v pw="$MONITOR_PASSWORD" <<'SQL'
SELECT 'CREATE ROLE holdem_monitor LOGIN'
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'holdem_monitor') \gexec
ALTER ROLE holdem_monitor WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE CONNECTION LIMIT 3 PASSWORD :'pw';
GRANT pg_monitor TO holdem_monitor;
SQL
echo "Metrics login for Postgres ready: role=holdem_monitor"
