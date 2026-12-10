#!/usr/bin/env bash
# Checks that Grafana's alerting is set up on the running stack (CI runs it):
#   - every rule in infra/grafana/provisioning/alerting/rules.yaml is loaded and evaluates without errors
#   - the Email contact point and the notification policy are there
#   - a test email through Grafana's SMTP settings arrives in Mailpit (local stack only)
#
#   GRAFANA_PASSWORD=$(docker compose exec -T grafana cat /run/secrets/grafana/admin-password) \
#     ./scripts/check-alerts.sh
#
# GRAFANA_URL defaults to http://localhost:3001, MAILPIT_URL to http://localhost:8025
# (SKIP_EMAIL=1 skips the email check).
set -euo pipefail

cd "$(dirname "$0")/.."

GRAFANA_URL="${GRAFANA_URL:-http://localhost:3001}"
MAILPIT_URL="${MAILPIT_URL:-http://localhost:8025}"
: "${GRAFANA_PASSWORD:?Set GRAFANA_PASSWORD (docker compose exec -T grafana cat /run/secrets/grafana/admin-password)}"

failures=0
pass() { echo "ok   $*"; }
fail() { echo "FAIL $*"; failures=$((failures + 1)); }
api() { curl -fsS -u "admin:$GRAFANA_PASSWORD" "$GRAFANA_URL$1"; }

expected=$(grep -c '^  - uid: ' infra/grafana/provisioning/alerting/rules.yaml)

loaded=$(api /api/v1/provisioning/alert-rules | jq 'length')
if [ "$loaded" = "$expected" ]; then
  pass "all $expected alert rules are loaded"
else
  fail "$loaded of $expected alert rules are loaded"
fi

# Rules are evaluated every minute: wait until each has run once, then look for errors.
for _ in $(seq 1 24); do
  rules=$(api /api/prometheus/grafana/api/v1/rules)
  unevaluated=$(jq '[.data.groups[].rules[] | select(.lastEvaluation == null or (.lastEvaluation | startswith("0001")))] | length' <<<"$rules")
  [ "$unevaluated" = 0 ] && break
  sleep 5
done
errors=$(jq -r '.data.groups[].rules[] | select(.health != "ok") | "\(.name): \(.lastError // .health)"' <<<"$rules")
if [ -z "$errors" ] && [ "$unevaluated" = 0 ]; then
  pass "every alert rule evaluates without errors"
else
  fail "alert rules not evaluated ($unevaluated) or failing:"
  echo "$errors" | sed 's/^/       /'
fi
echo "     firing now: $(jq -r '[.data.groups[].rules[] | select(.state == "firing") | .name] | join(", ")' <<<"$rules")"

if api /api/v1/provisioning/contact-points | jq -e 'any(.[]; .name == "Email" and .type == "email")' > /dev/null; then
  pass "the Email contact point is set up"
else
  fail "no Email contact point"
fi
if api /api/v1/provisioning/policies | jq -e '.receiver == "Email" and (.routes | length) >= 3' > /dev/null; then
  pass "the notification policy is set up"
else
  fail "the notification policy is missing its routes"
fi

if [ "${SKIP_EMAIL:-}" != 1 ]; then
  address=$(api /api/v1/provisioning/contact-points | jq -r 'first(.[] | select(.name == "Email")) | .settings.addresses')
  before=$(curl -fsS "$MAILPIT_URL/api/v1/search?query=to:$address" | jq '.messages_count')
  # Grafana's "Test" button for a contact point.
  curl -fsS -u "admin:$GRAFANA_PASSWORD" -X POST -H 'Content-Type: application/json' \
    "$GRAFANA_URL/apis/notifications.alerting.grafana.app/v1beta1/namespaces/default/receivers/$(printf Email | base64 | tr -d '=')/test" \
    -d "{\"integration\":{\"uid\":\"holdem-email\",\"type\":\"email\",\"version\":\"v1\",\"settings\":{\"addresses\":\"$address\"}}}" > /dev/null
  arrived=0
  for _ in $(seq 1 10); do
    now=$(curl -fsS "$MAILPIT_URL/api/v1/search?query=to:$address" | jq '.messages_count')
    if [ "$now" -gt "$before" ]; then arrived=1; break; fi
    sleep 1
  done
  if [ "$arrived" = 1 ]; then
    pass "a test alert email reached Mailpit"
  else
    fail "the test alert email didn't reach Mailpit"
  fi
fi

if [ "$failures" -gt 0 ]; then
  echo "$failures check(s) failed"
  exit 1
fi
echo "Alerting is set up."
