#!/usr/bin/env bash
# Builds Blackhawk for Android. Implementation lives in the blackhawk repo
# (preferred from the third_party/blackhawk git submodule for F-Droid and clean checkouts).
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WALLET_ROOT="$(cd "$HERE/.." && pwd)"
export WALLET_ROOT
if [[ -z "${BLACKHAWK_ROOT:-}" ]]; then
    if [[ -f "$WALLET_ROOT/third_party/blackhawk/scripts/build-android.sh" ]]; then
        BLACKHAWK_ROOT="$WALLET_ROOT/third_party/blackhawk"
    else
        BLACKHAWK_ROOT="$WALLET_ROOT/../blackhawk"
    fi
fi
export BLACKHAWK_ROOT
exec "${BLACKHAWK_SCRIPTS:-$BLACKHAWK_ROOT/scripts}/build-android.sh"
