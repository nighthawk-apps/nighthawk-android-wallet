#!/usr/bin/env bash
# Random answer delay between MIN and MAX seconds (inclusive). Used by e2e-two-phone-chat-call.sh.
set -euo pipefail
MIN="${REALWORLD_ANSWER_DELAY_MIN_SEC:-3}"
MAX="${REALWORLD_ANSWER_DELAY_MAX_SEC:-42}"
if (( MIN > MAX )); then
  echo "$MIN"
  exit 0
fi
echo $((MIN + RANDOM % (MAX - MIN + 1)))