#!/usr/bin/env bash
# Two Volla phones on Mac Studio: export cards, pair DMs, audio + video call signaling.
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
SERIAL_A="${SERIAL_A:-KBVL2408100147}"
SERIAL_B="${SERIAL_B:-KBVL2408100253}"
PKG=com.nighthawkwallet.android.testnet
TEST_RUNNER="$PKG.test/com.nighthawkapps.lib.android.test.NighthawkUiTestRunner"
TEST_CLASS="com.nighthawkwallet.android.ChatCallTwoPhoneE2eInstrumentedTest"
WORKDIR="${WORKDIR:-/tmp/nh-e2e-$$}"
LABEL_ON_A="phoneB"
LABEL_ON_B="phoneA"
CARD_FILE="nh_e2e_my_card.txt"

mkdir -p "$WORKDIR"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

realworld_answer_delay_sec() {
  local fallback="${1:-12}"
  if [[ "${REAL_WORLD_E2E:-1}" != "1" ]]; then
    echo "$fallback"
    return
  fi
  bash "$HERE/e2e-realworld-call-delays.sh"
}

run_instr() {
  local serial="$1"
  shift
  local log="$WORKDIR/inst-${serial}-$(date +%s).log"
  if ! "$ADB" -s "$serial" shell am instrument -w -r \
    -e debug false \
    -e e2e_fgs 1 \
    "$@" \
    "$TEST_RUNNER" >"$log" 2>&1; then
    tail -40 "$log"
    return 1
  fi
  if ! grep -q "OK (1 test)" "$log"; then
    echo "Instrument run failed on $serial:" >&2
    tail -50 "$log" >&2
    return 1
  fi
  tail -12 "$log"
}

pull_card() {
  local serial="$1" out_local="$2"
  "$ADB" -s "$serial" exec-out run-as "$PKG" cat "files/$CARD_FILE" >"$out_local"
}

export_card() {
  local serial="$1" out_local="$2"
  run_instr "$serial" \
    -e class "$TEST_CLASS#e2eMode" \
    -e e2e_mode export_card \
    -e e2e_irc_nick "nh_${serial: -6}"
  pull_card "$serial" "$out_local"
}

import_card() {
  local serial="$1" card_local="$2" label="$3"
  local b64
  b64=$(base64 <"$card_local" | tr -d '\n')
  run_instr "$serial" \
    -e class "$TEST_CLASS#e2eMode" \
    -e e2e_mode import_card \
    -e e2e_peer_label "$label" \
    -e e2e_card_b64 "$b64" \
    -e e2e_irc_nick "nh_${serial: -6}"
}

chat_connect() {
  local serial="$1" peer="${2:-}"
  run_instr "$serial" \
    -e class "$TEST_CLASS#e2eMode" \
    -e e2e_mode chat_connect \
    -e ping 0 \
    -e e2e_peer_label "$peer" \
    -e e2e_irc_nick "nh_${serial: -6}"
}

call_flow() {
  local caller_serial="$1" callee_serial="$2" peer_on_caller="$3" peer_on_callee="$4" video="${5:-0}" verify_media="${6:-0}"
  local answer_delay_sec="${7:-0}" active_hold_sec="${8:-0}" hangup_role="${9:-caller}"
  echo "=== Background callee waiting (video=$video verify_media=$verify_media answer_delay=${answer_delay_sec}s hold=${active_hold_sec}s hangup=$hangup_role) on $callee_serial ==="
  "$ADB" -s "$callee_serial" logcat -c || true
  "$ADB" -s "$caller_serial" logcat -c || true
  run_instr "$callee_serial" \
    -e class "$TEST_CLASS#e2eMode" \
    -e e2e_mode "$( [[ "$verify_media" == "1" ]] && echo verify_media_linked || echo call_wait_incoming )" \
    -e e2e_role callee \
    -e e2e_peer_label "$peer_on_callee" \
    -e video "$video" \
    -e verify_media "$verify_media" \
    -e allow_direct_p2p "$verify_media" \
    -e answer_delay_sec "$answer_delay_sec" \
    -e active_hold_sec "$active_hold_sec" \
    -e hangup_role "$hangup_role" &
  local callee_pid=$!
  local waited=0
  while (( waited < 120 )); do
    if "$ADB" -s "$callee_serial" logcat -d -s ChatCallTwoPhoneE2e | grep -q "E2E_CALLEE_READY"; then
      break
    fi
    if ! kill -0 "$callee_pid" 2>/dev/null; then
      echo "Callee instrumentation exited before E2E_CALLEE_READY" >&2
      wait "$callee_pid" || true
      return 1
    fi
    sleep 1
    waited=$((waited + 1))
  done
  if (( waited >= 120 )); then
    echo "Timed out waiting for E2E_CALLEE_READY on $callee_serial" >&2
    "$ADB" -s "$callee_serial" logcat -d -t 80 | tail -40 >&2
    kill "$callee_pid" 2>/dev/null || true
    return 1
  fi
  sleep 2
  local bg_pid=""
  if [[ "${BACKGROUND_DURING_HOLD:-0}" == "1" && "$active_hold_sec" -ge 30 ]]; then
    (
      for _ in $(seq 1 150); do
        # Whichever side hangs up holds the call and logs CALL_ACTIVE_HOLD.
        if "$ADB" -s "$caller_serial" logcat -d -s ChatCallTwoPhoneE2e | grep -q "CALL_ACTIVE_HOLD" ||
          "$ADB" -s "$callee_serial" logcat -d -s ChatCallTwoPhoneE2e | grep -q "CALL_ACTIVE_HOLD"; then
          sleep 8
          "$ADB" -s "$caller_serial" shell input keyevent KEYCODE_HOME || true
          "$ADB" -s "$callee_serial" shell input keyevent KEYCODE_HOME || true
          echo "BACKGROUND_HOME caller=$caller_serial callee=$callee_serial"
          exit 0
        fi
        sleep 1
      done
      echo "BACKGROUND_HOME missed CALL_ACTIVE_HOLD" >&2
      exit 1
    ) &
    bg_pid=$!
  fi
  echo "=== Caller outgoing on $caller_serial ==="
  local caller_rc=0
  run_instr "$caller_serial" \
    -e class "$TEST_CLASS#e2eMode" \
    -e e2e_mode "$( [[ "$verify_media" == "1" ]] && echo verify_media_linked || echo call_outgoing )" \
    -e e2e_role caller \
    -e e2e_peer_label "$peer_on_caller" \
    -e video "$video" \
    -e verify_media "$verify_media" \
    -e allow_direct_p2p "$verify_media" \
    -e answer_delay_sec "$answer_delay_sec" \
    -e active_hold_sec "$active_hold_sec" \
    -e hangup_role "$hangup_role" \
    -e expect_ringing 1 || caller_rc=$?
  local callee_rc=0
  wait "$callee_pid" || callee_rc=$?
  if [[ -n "$bg_pid" ]]; then
    wait "$bg_pid" || return 1
  fi
  if (( caller_rc != 0 || callee_rc != 0 )); then
    echo "call_flow failed (caller_rc=$caller_rc callee_rc=$callee_rc); logcat tails:" >&2
    echo "--- Caller ($caller_serial) ---" >&2
    "$ADB" -s "$caller_serial" logcat -d -t 250 | grep -iE 'ChatCallTwoPhoneE2e|DarkfiChatCall|NhRtc|CallEngine|NHCALL|darkirc|DarkfiChat' | tail -50 >&2 || true
    echo "--- Callee ($callee_serial) ---" >&2
    "$ADB" -s "$callee_serial" logcat -d -t 250 | grep -iE 'ChatCallTwoPhoneE2e|DarkfiChatCall|NhRtc|CallEngine|NHCALL|darkirc|DarkfiChat' | tail -50 >&2 || true
    return 1
  fi
  if [[ "$verify_media" == "1" ]]; then
    echo "=== Media linked logcat verification ==="
    "$ADB" -s "$caller_serial" logcat -d -s ChatCallTwoPhoneE2e | grep -E "CALL_RING_CONFIRMED|MEDIA_LINKED_OUT_OK|CALL_HOLD_DONE" || true
    "$ADB" -s "$callee_serial" logcat -d -s ChatCallTwoPhoneE2e | grep -E "CALL_IN_RINGING|MEDIA_LINKED_IN_OK|CALL_HOLD_DONE" || true
  fi
}

echo "Workdir: $WORKDIR"
SKIP_SETUP="${SKIP_SETUP:-0}"

if [[ -n "${APK:-}" && -n "${TEST_APK:-}" ]]; then
  echo "Installing APKs…"
  "$ADB" -s "$SERIAL_A" install -r "$APK"
  "$ADB" -s "$SERIAL_B" install -r "$APK"
  "$ADB" -s "$SERIAL_A" install -r "$TEST_APK"
  "$ADB" -s "$SERIAL_B" install -r "$TEST_APK"
fi

for S in "$SERIAL_A" "$SERIAL_B"; do
  "$ADB" -s "$S" shell pm grant "$PKG" android.permission.RECORD_AUDIO 2>/dev/null || true
  "$ADB" -s "$S" shell pm grant "$PKG" android.permission.CAMERA 2>/dev/null || true
done

echo "=== Force-stop so the next instrumented start uses Direct, not a leftover Nym daemon ==="
for S in "$SERIAL_A" "$SERIAL_B"; do
  "$ADB" -s "$S" shell am force-stop "$PKG" || true
done

if [[ "${RESET_DARKIRC_LAB:-0}" == "1" && "$SKIP_SETUP" != "1" ]]; then
  echo "=== Resetting lab DarkIRC DB + ratchet state on both phones ==="
  for S in "$SERIAL_A" "$SERIAL_B"; do
    "$ADB" -s "$S" shell am force-stop "$PKG" || true
    "$ADB" -s "$S" shell run-as "$PKG" rm -rf files/darkirc/darkirc_db || true
  done
fi

if [[ "$SKIP_SETUP" == "1" ]]; then
  echo "=== SKIP_SETUP=1: assuming DMs paired and DarkIRC up (open wallet Chat on both phones first) ==="
else

echo "=== Export contact cards ==="
export_card "$SERIAL_A" "$WORKDIR/cardA.txt"
export_card "$SERIAL_B" "$WORKDIR/cardB.txt"
head -c 160 "$WORKDIR/cardA.txt"; echo "… (A)"
head -c 160 "$WORKDIR/cardB.txt"; echo "… (B)"

echo "=== Cross-import ==="
import_card "$SERIAL_A" "$WORKDIR/cardB.txt" "$LABEL_ON_A"
import_card "$SERIAL_B" "$WORKDIR/cardA.txt" "$LABEL_ON_B"

chat_connect_with_retry() {
  local serial="$1" peer="$2" attempt
  for attempt in 1 2 3; do
    echo "chat_connect $serial attempt $attempt"
    if chat_connect "$serial" "$peer"; then
      return 0
    fi
    sleep 10
  done
  return 1
}

echo "=== Connect DarkIRC (direct; parallel) ==="
chat_connect_with_retry "$SERIAL_A" "$LABEL_ON_A" &
pid_a=$!
chat_connect_with_retry "$SERIAL_B" "$LABEL_ON_B" &
pid_b=$!
wait "$pid_a" || exit 1
wait "$pid_b" || exit 1

echo "=== DM mesh grace (overlap both sides before call warm) ==="
sleep 35

fi

D_AUDIO_RING="$(realworld_answer_delay_sec 12)"
echo "=== Live RTC audio: ring ~${D_AUDIO_RING}s (random), answer, brief hang up (foreground) ==="
call_flow "$SERIAL_A" "$SERIAL_B" "$LABEL_ON_A" "$LABEL_ON_B" 0 1 "$D_AUDIO_RING" 3 callee || exit 1

echo "=== Live RTC audio: random ring, 60s hold, Home after media is up ==="
sleep $((RANDOM % 12 + 4))
D_AUDIO_HOLD_RING="$(realworld_answer_delay_sec 8)"
BACKGROUND_DURING_HOLD=1 call_flow "$SERIAL_A" "$SERIAL_B" "$LABEL_ON_A" "$LABEL_ON_B" 0 1 "$D_AUDIO_HOLD_RING" 60 callee || exit 1

echo "=== Live RTC video: random ring, 60s hold, Home after media is up ==="
sleep $((RANDOM % 12 + 4))
D_VIDEO_RING="$(realworld_answer_delay_sec 18)"
BACKGROUND_DURING_HOLD=1 call_flow "$SERIAL_B" "$SERIAL_A" "$LABEL_ON_B" "$LABEL_ON_A" 1 1 "$D_VIDEO_RING" 60 callee || exit 1

echo "E2E OK"