#!/usr/bin/env bash
# Builds Blackhawk for Android. Implementation lives in the blackhawk repo.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WALLET_ROOT="$(cd "$HERE/.." && pwd)"
export WALLET_ROOT
exec "${BLACKHAWK_SCRIPTS:-$WALLET_ROOT/../blackhawk/scripts}/build-android.sh"
