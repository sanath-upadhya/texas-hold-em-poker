#!/usr/bin/env bash
# Exports recorded hands for training, as JSON lines (see holdem/records.py for the shape):
# practice hands from bot_hands, and public-table hands from the hand history. Private-table
# hands are left out. No user ids, names or emails: seats are numbers only.
#
#   training/scripts/export-hands.sh [days] [out-file]     (defaults: 90, training/data/hands.jsonl)
#
# Runs psql in the compose stack's db container. To read another database, set PSQL to a command
# that takes psql's arguments, e.g. PSQL="psql postgresql://holdem@db.example:5432/holdem".
set -euo pipefail

days="${1:-90}"
here="$(cd "$(dirname "$0")/.." && pwd)"
out="${2:-$here/data/hands.jsonl}"
[[ "$days" =~ ^[0-9]+$ ]] || { echo "days must be a whole number" >&2; exit 2; }
mkdir -p "$(dirname "$out")"
if [[ -n "${PSQL:-}" ]]; then
  read -r -a psql <<<"$PSQL"
else
  psql=(docker compose -f "$here/../docker-compose.yml" exec -T db psql -U holdem -d holdem)
fi

"${psql[@]}" -X -q -t -A -v ON_ERROR_STOP=1 -v days="$days" >"$out" <<'SQL'
SELECT json_build_object('source', 'practice', 'playedAt', played_at, 'hand', hand)
FROM bot_hands
WHERE played_at >= now() - make_interval(days => :days)
ORDER BY played_at;

SELECT json_build_object(
    'source', 'table', 'playedAt', h.ended_at,
    'hand', json_build_object(
        'format', 1, 'smallBlind', h.small_blind, 'bigBlind', h.big_blind, 'ante', h.ante,
        'button', h.dealer_seat,
        'board', (SELECT coalesce(json_agg(substr(h.board, i, 2) ORDER BY i), '[]')
                  FROM generate_series(1, length(h.board), 2) i),
        'seats', (SELECT json_agg(json_build_object(
                      'seat', p.seat_index, 'human', true, 'startingStack', p.starting_stack,
                      'endingStack', p.starting_stack + p.net_result,
                      'cards', CASE WHEN p.hole_cards IS NULL THEN NULL
                               ELSE json_build_array(substr(p.hole_cards, 1, 2), substr(p.hole_cards, 3, 2)) END,
                      'outcome', p.final_status, 'handRank', p.hand_rank) ORDER BY p.seat_index)
                  FROM hand_players p WHERE p.hand_id = h.id),
        'actions', (SELECT json_agg(json_build_object(
                        'seat', p.seat_index, 'street', a.betting_round, 'type', a.action_type,
                        'amount', a.amount, 'streetTotal', a.street_total) ORDER BY a.sequence)
                    FROM hand_actions a
                    JOIN hand_players p ON p.hand_id = a.hand_id AND p.user_id = a.user_id
                    WHERE a.hand_id = h.id)))
FROM hands h
JOIN poker_tables t ON t.id = h.table_id
WHERE t.host_user_id IS NULL
  AND h.ended_at >= now() - make_interval(days => :days)
  -- Hands from before blinds were saved as actions (V15) can't be replayed.
  AND EXISTS (SELECT 1 FROM hand_actions a WHERE a.hand_id = h.id AND a.action_type = 'BIG_BLIND')
ORDER BY h.ended_at;
SQL

echo "Exported $(wc -l <"$out" | tr -d ' ') hands to $out" >&2
