#!/bin/sh
# Grafana's entrypoint (docker-compose.yml): writes where alerts go from this server's settings,
# then starts Grafana as usual (/run.sh).
#
# The alert rules are plain files (infra/grafana/provisioning/alerting/rules.yaml). Who gets them
# depends on settings that differ per server and on secrets, so that part is written here, into a
# copy of the provisioning folder that only lives inside the container:
#
#   ALERT_EMAIL                 every alert goes here by email (required in production)
#   TELEGRAM_CHAT_ID            with the bot token file below: urgent alerts also go to Telegram
#   /run/secrets/grafana/telegram-bot-token   the Telegram bot's token (copied by openbao-init)
#   /run/secrets/grafana/smtp-password        the SMTP key for alert emails (copied by openbao-init)
#   HEALTHCHECKS_HEARTBEAT_URL  Healthchecks.io ping URL; Grafana pings it every minute, so the
#                               check there goes red when this server or its alerting stops
#   ALERT_QUIET_HOURS           HH:MM-HH:MM (default 23:00-07:00): no Telegram messages then; urgent
#                               alerts still firing when it ends are sent then. Empty: no quiet hours
#   ALERT_TIMEZONE              time zone of the quiet hours (default America/New_York)
#
# Email arrives at any hour. Without Telegram set up, urgent alerts go by email only.
set -eu

SRC=/etc/grafana/provisioning
OUT=/tmp/grafana-provisioning
SECRETS=/run/secrets/grafana

rm -rf "$OUT"
cp -r "$SRC" "$OUT"
mkdir -p "$OUT/alerting" "$OUT/plugins"
umask 077

log() { echo "grafana-start: $*"; }

# Strings are written single-quoted in YAML: double every ' inside.
yaml_str() { printf "'%s'" "$(printf '%s' "$1" | sed "s/'/''/g")"; }

ALERT_EMAIL="${ALERT_EMAIL:-}"
if [ -z "$ALERT_EMAIL" ]; then
  echo "grafana-start: ALERT_EMAIL is not set; alerts need an address to go to." >&2
  exit 1
fi

if [ -s "$SECRETS/smtp-password" ]; then
  GF_SMTP_PASSWORD="$(cat "$SECRETS/smtp-password")"
  export GF_SMTP_PASSWORD
fi

TELEGRAM=0
if [ -n "${TELEGRAM_CHAT_ID:-}" ] && [ -s "$SECRETS/telegram-bot-token" ]; then
  TELEGRAM=1
  log "urgent alerts go to Telegram and email"
else
  log "Telegram not set up (TELEGRAM_CHAT_ID and the bot token file); urgent alerts go by email only"
fi

HEARTBEAT_URL="${HEALTHCHECKS_HEARTBEAT_URL:-}"
if [ -n "$HEARTBEAT_URL" ]; then
  log "heartbeat goes to Healthchecks.io every minute"
else
  log "no HEALTHCHECKS_HEARTBEAT_URL; the heartbeat alert is muted"
fi

# Refuse to silently downgrade a production Grafana to the local settings. Recreating the
# container on the server without docker-compose.prod.yml and /etc/holdem/holdem.env (a bare
# `docker compose up -d --force-recreate grafana`) gives it Mailpit SMTP, the default local
# ALERT_EMAIL and no heartbeat URL: alert email then fails on the missing mailpit host and the
# heartbeat is muted, while Grafana itself looks healthy (Dec 2026). Production settings leave
# a marker in the data volume; a later start with only local settings stops instead, loudly.
# Local development never writes the marker, so it is unaffected. To retire a production
# Grafana on purpose, delete the marker file named in the error.
PROD_MARKER=/var/lib/grafana/.holdem-prod-alerting
case "${GF_SMTP_HOST:-}" in
  mailpit|mailpit:*) LOCAL_SMTP=1 ;;
  *) LOCAL_SMTP=0 ;;
esac
if [ "$LOCAL_SMTP" = 1 ] && { [ -n "$HEARTBEAT_URL" ] || [ -n "${TELEGRAM_CHAT_ID:-}" ] || [ "$ALERT_EMAIL" != "alerts@holdem.local" ]; }; then
  echo "grafana-start: production alert settings are set (heartbeat/Telegram/ALERT_EMAIL) but" >&2
  echo "grafana-start: GF_SMTP_HOST is '${GF_SMTP_HOST:-}', the local Mailpit. On the server," >&2
  echo "grafana-start: recreate Grafana with both compose files and /etc/holdem/holdem.env" >&2
  echo "grafana-start: loaded (docs/operations.md, Production settings), not a bare compose up." >&2
  exit 1
fi
if [ "$LOCAL_SMTP" = 0 ] || [ -n "$HEARTBEAT_URL" ]; then
  # Production alerting: remember it in the data volume (best effort; a read-only volume
  # only loses the guard below, never alerting itself).
  printf 'production alerting configured; see grafana-start.sh\n' > "$PROD_MARKER" 2>/dev/null \
    || log "warning: could not write $PROD_MARKER; the local-settings guard is off"
elif [ -e "$PROD_MARKER" ]; then
  echo "grafana-start: this Grafana data volume was configured for production alerting, but" >&2
  echo "grafana-start: it is starting with the local settings (Mailpit SMTP, no heartbeat URL)." >&2
  echo "grafana-start: That usually means it was recreated on the server without" >&2
  echo "grafana-start: docker-compose.prod.yml and /etc/holdem/holdem.env. Recreate it with" >&2
  echo "grafana-start: both compose files and that env loaded (docs/operations.md, Production" >&2
  echo "grafana-start: settings). If local settings are intended, delete $PROD_MARKER" >&2
  echo "grafana-start: from the grafana-data volume and start again." >&2
  exit 1
fi

# Quiet hours: HH:MM-HH:MM, past midnight allowed (23:00-07:00 = 23:00-24:00 and 00:00-07:00).
QUIET="${ALERT_QUIET_HOURS-23:00-07:00}"
TZ_NAME="${ALERT_TIMEZONE:-America/New_York}"
quiet_ranges=""
if [ -n "$QUIET" ]; then
  if ! printf '%s' "$QUIET" | grep -Eq '^([01][0-9]|2[0-3]):[0-5][0-9]-([01][0-9]|2[0-4]):[0-5][0-9]$'; then
    echo "grafana-start: ALERT_QUIET_HOURS must look like 23:00-07:00, not '$QUIET'" >&2
    exit 1
  fi
  from="${QUIET%-*}"
  to="${QUIET#*-}"
  if [ "$from" \< "$to" ]; then
    quiet_ranges="            - start_time: '$from'
              end_time: '$to'"
  else
    quiet_ranges="            - start_time: '$from'
              end_time: '24:00'
            - start_time: '00:00'
              end_time: '$to'"
  fi
  log "quiet hours $from to $to ($TZ_NAME): no Telegram messages then"
fi

{
  echo "# Written by grafana-start.sh at every start; changes made here are lost."
  echo "apiVersion: 1"
  echo
  echo "contactPoints:"
  echo "  - orgId: 1"
  echo "    name: Email"
  echo "    receivers:"
  echo "      - uid: holdem-email"
  echo "        type: email"
  echo "        settings:"
  echo "          addresses: $(yaml_str "$ALERT_EMAIL")"
  echo "          singleEmail: true"
  echo "          subject: '{{ template \"holdem.subject\" . }}'"
  echo "          message: '{{ template \"holdem.message\" . }}'"
  if [ "$TELEGRAM" = 1 ]; then
    echo "  - orgId: 1"
    echo "    name: Telegram"
    echo "    receivers:"
    echo "      - uid: holdem-telegram"
    echo "        type: telegram"
    echo "        settings:"
    echo "          bottoken: $(yaml_str "$(cat "$SECRETS/telegram-bot-token")")"
    echo "          chatid: $(yaml_str "$TELEGRAM_CHAT_ID")"
    echo "          parse_mode: None"
    echo "          message: '{{ template \"holdem.message\" . }}'"
  fi
  if [ -n "$HEARTBEAT_URL" ]; then
    echo "  - orgId: 1"
    echo "    name: Heartbeat"
    echo "    receivers:"
    echo "      - uid: holdem-heartbeat"
    echo "        type: webhook"
    echo "        settings:"
    echo "          url: $(yaml_str "$HEARTBEAT_URL")"
    echo "          httpMethod: POST"
    echo "        disableResolveMessage: true"
  fi
  echo
  echo "muteTimes:"
  echo "  # Used for the heartbeat while no Healthchecks.io URL is set, so it never sends anything."
  echo "  - orgId: 1"
  echo "    name: always"
  echo "    time_intervals:"
  echo "      - times:"
  echo "          - start_time: '00:00'"
  echo "            end_time: '24:00'"
  if [ -n "$quiet_ranges" ]; then
    echo "  - orgId: 1"
    echo "    name: quiet-hours"
    echo "    time_intervals:"
    echo "      - location: $(yaml_str "$TZ_NAME")"
    echo "        times:"
    echo "$quiet_ranges"
  fi
  echo
  echo "policies:"
  echo "  - orgId: 1"
  echo "    receiver: Email"
  echo "    group_by: ['alertname', 'grafana_folder']"
  echo "    group_wait: 30s"
  echo "    group_interval: 5m"
  echo "    repeat_interval: 4h"
  echo "    routes:"
  echo "      # The heartbeat only ever goes to Healthchecks.io."
  echo "      - object_matchers: [['heartbeat', '=', 'true']]"
  if [ -n "$HEARTBEAT_URL" ]; then
    echo "        receiver: Heartbeat"
  else
    echo "        receiver: Email"
    echo "        mute_time_intervals: [always]"
  fi
  echo "        group_by: ['alertname']"
  echo "        group_wait: 0s"
  echo "        group_interval: 1m"
  echo "        repeat_interval: 30s"
  if [ "$TELEGRAM" = 1 ]; then
    echo "      # Urgent: Telegram too (not in quiet hours), then on to the email routes below."
    echo "      - object_matchers: [['severity', '=', 'urgent']]"
    echo "        receiver: Telegram"
    echo "        repeat_interval: 2h"
    [ -n "$quiet_ranges" ] && echo "        mute_time_intervals: [quiet-hours]"
    echo "        continue: true"
  fi
  echo "      - object_matchers: [['severity', '=', 'urgent']]"
  echo "        receiver: Email"
  echo "        repeat_interval: 4h"
  echo "      # Warnings: one email, then a reminder a day while it still fires."
  echo "      - object_matchers: [['severity', '=', 'warning']]"
  echo "        receiver: Email"
  echo "        repeat_interval: 24h"
} > "$OUT/alerting/notifications.yaml"

export GF_PATHS_PROVISIONING="$OUT"
exec /run.sh "$@"
