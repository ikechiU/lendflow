#!/usr/bin/env bash
# Is the live site working for a visitor? Checks from outside, through Cloudflare and Nginx:
#   1. /api/health is UP, which includes the database
#   2. the landing page and the script it starts with both load
#   3. the API prices a loan correctly
# Anything failing is tried again for about 3 minutes, so a deploy's restart doesn't count as an outage.
#
# Usage: ./uptime.sh [site]        Retry settings: UPTIME_ATTEMPTS, UPTIME_WAIT (seconds)
set -uo pipefail

site="${1:-https://lendflow.ikechi.dev}"
attempts="${UPTIME_ATTEMPTS:-7}"
wait="${UPTIME_WAIT:-30}"

get() { curl -fsS --max-time 10 "$@"; }

health() { get "$site/api/health" | grep -q '"status":"UP"'; }

page() {
  local script
  script=$(get "$site/" | grep -oE '/assets/[^"]+\.js' | head -1)
  [[ -n "$script" ]] && get -o /dev/null "$site$script"
}

# $10,000 at 12% over 12 months is 888.49 a month.
price() {
  get "$site/api/v1/schedule/preview" -H 'Content-Type: application/json' -d \
    '{"principal": 10000, "annualRatePercent": 12, "termCount": 12, "frequency": "MONTHLY", "method": "REDUCING_BALANCE"}' \
    | grep -q '888\.49'
}

status=0
for check in health page price; do
  for ((i = 1; ; i++)); do
    if "$check"; then
      echo "ok    $check"
      break
    fi
    if ((i >= attempts)); then
      echo "FAIL  $check, after $attempts attempts on $site"
      [[ -n "${GITHUB_ACTIONS:-}" ]] && echo "::error::$site: the $check check failed"
      status=1
      break
    fi
    sleep "$wait"
  done
done
exit "$status"
