#!/bin/bash
# Healthy while the last good backup (or, before the first one, the start) is under 26 hours old.
set -eu
newest=0
for f in /backups/.last-success /backups/.started; do
  [ -f "$f" ] && [ "$(cat "$f")" -gt "$newest" ] && newest=$(cat "$f")
done
[ $(( $(date +%s) - newest )) -lt $(( 26 * 3600 )) ]
