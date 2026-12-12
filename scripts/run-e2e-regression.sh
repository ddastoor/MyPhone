#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

export PATH="$HOME/.local/bin:$HOME/.maestro/bin:${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools:${ANDROID_HOME:-$HOME/Android/Sdk}/emulator:$PATH"

# Polls a shell condition instead of sleeping a fixed time: fast emulators move on at once, slow
# (cold KVM, CI) ones get up to the timeout. Usage: wait_until <seconds> <command...>
wait_until() {
  local timeout_s="$1"; shift
  local deadline=$((SECONDS + timeout_s))
  while (( SECONDS < deadline )); do
    if "$@" >/dev/null 2>&1; then return 0; fi
    sleep 0.5
  done
  return 1
}
telecom_mentions() { adb -s "$SERIAL" shell dumpsys telecom 2>/dev/null | grep -q "$1"; }
# Newer Android masks numbers in dumpsys telecom; the call log shows the call either way.
call_logged() {
  adb -s "$SERIAL" shell content query --uri content://call_log/calls --projection number 2>/dev/null | grep -q "$1"
}
# Telecom masks numbers in its dump (***), so a new incoming call is detected by its count.
incoming_count() { adb -s "$SERIAL" shell dumpsys telecom 2>/dev/null | grep -c "(MT - incoming)" || true; }
INCOMING_BEFORE=0
call_seen() { telecom_mentions "$1" || call_logged "$1" || (( $(incoming_count) > INCOMING_BEFORE )); }
incall_visible() { adb -s "$SERIAL" shell dumpsys window windows 2>/dev/null | grep -q "InCallActivity"; }
screen_contains() {
  adb -s "$SERIAL" shell uiautomator dump /sdcard/e2e_probe.xml >/dev/null 2>&1 &&
    adb -s "$SERIAL" shell cat /sdcard/e2e_probe.xml 2>/dev/null | grep -q "$1"
}

VERSION_NAME="$(grep -E '^VERSION_NAME=' version.properties | cut -d= -f2- | tr -d '[:space:]')"
APK_PATH="${1:-dist/MyPhone-v${VERSION_NAME}.apk}"

if [[ ! -f "$APK_PATH" ]]; then
  echo "==> APK not found at $APK_PATH; building assembleDebug..."
  ./gradlew assembleDebug
  APK_PATH="app/build/outputs/apk/debug/app-debug.apk"
fi

if [[ "${ANDROID_E2E_INSIDE_RUNNER:-0}" != "1" ]]; then
  exec "$ROOT_DIR/scripts/android-headless-runner.sh" --avd agent_phone -- "$0" "$APK_PATH"
fi

SERIAL="${ANDROID_SERIAL:?ANDROID_SERIAL must be set by android-headless-runner}"
REPORT_DIR="build/reports/e2e"
MAESTRO_DIR="build/reports/maestro"
mkdir -p "$REPORT_DIR" "$MAESTRO_DIR"

echo "==> Installing $APK_PATH onto $SERIAL..."
adb -s "$SERIAL" uninstall com.myphone.dialer >/dev/null 2>&1 || true
adb -s "$SERIAL" install -r -g "$APK_PATH"

echo "==> Assigning DIALER and CALL_SCREENING roles to com.myphone.dialer..."
adb -s "$SERIAL" shell cmd role add-role-holder android.app.role.DIALER com.myphone.dialer >/dev/null 2>&1 || true
adb -s "$SERIAL" shell cmd role add-role-holder android.app.role.CALL_SCREENING com.myphone.dialer >/dev/null 2>&1 || true
adb -s "$SERIAL" shell appops set com.myphone.dialer SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true

echo "==> Cleaning any stale E2E fixture contacts on $SERIAL..."
adb -s "$SERIAL" shell "content delete --uri 'content://com.android.contacts/raw_contacts?caller_is_syncadapter=true' --where \"display_name IN ('Khushnaz E2E', 'Rohan Desai', 'Mira Twonum E2E')\"" >/dev/null 2>&1 || true

# A contact with two numbers, written straight into Android's contacts database, for the
# "Choose number" / default number flow (12_choose_number.yaml).
echo "==> Adding a two-number E2E contact..."
adb -s "$SERIAL" shell "content insert --uri content://com.android.contacts/raw_contacts --bind starred:i:0" >/dev/null 2>&1 || true
MIRA_RAW="$(adb -s "$SERIAL" shell "content query --uri content://com.android.contacts/raw_contacts --projection _id --sort '_id DESC'" 2>/dev/null | tr -d '\r' | sed -nE '1s/.*_id=([0-9]+).*/\1/p')"
if [ -n "$MIRA_RAW" ]; then
  adb -s "$SERIAL" shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$MIRA_RAW --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'Mira Twonum E2E'" >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$MIRA_RAW --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:+919876500011 --bind data2:i:2" >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$MIRA_RAW --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:+912226009922 --bind data2:i:3" >/dev/null 2>&1 || true
  echo "    raw contact $MIRA_RAW"
else
  echo "    could not add the contact (flow 12 will fail)"
fi

adb -s "$SERIAL" logcat -c

# Performance: cold start (best of 3, after a short settle), then capture StrictMode lines and frame
# statistics for the whole UI run. Informational only; printed by scripts/e2e_perf_report.py.
echo "==> Cold start (am start -W, TotalTime in ms):"
COLD_STARTS=()
for i in 1 2 3; do
  adb -s "$SERIAL" shell am force-stop com.myphone.dialer >/dev/null 2>&1 || true
  sleep 2
  t="$(adb -s "$SERIAL" shell am start -W -n com.myphone.dialer/.MainActivity 2>/dev/null | tr -d '\r' | awk -F': ' '/TotalTime/ {print $2}')"
  COLD_STARTS+=("${t:-?}")
done
echo "    ${COLD_STARTS[*]}"
adb -s "$SERIAL" shell dumpsys gfxinfo com.myphone.dialer reset >/dev/null 2>&1 || true
adb -s "$SERIAL" logcat -v brief -s StrictMode:D > "$REPORT_DIR/strictmode.txt" 2>/dev/null &
STRICTMODE_PID=$!

TODAY_MMDD="$(adb -s "$SERIAL" shell date +%m-%d 2>/dev/null | tr -d '\r\n')"
if [ -z "$TODAY_MMDD" ]; then
  TODAY_MMDD="$(date +%m-%d)"
fi
echo "==> Running Maestro E2E regression flows (TODAY_MMDD=$TODAY_MMDD)..."
# One flow at a time, in the order of .maestro/config.yaml: a failure doesn't stop the others, and
# the screen at the moment of failure (visible texts, ids, positions) is printed to the log.
dump_screen() {
  local label="$1"
  adb -s "$SERIAL" shell uiautomator dump /sdcard/e2e_fail.xml >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell cat /sdcard/e2e_fail.xml > "$REPORT_DIR/fail_${label}.xml" 2>/dev/null || true
  adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/fail_${label}.png" 2>/dev/null || true
  python3 - "$REPORT_DIR/fail_${label}.xml" <<'PY' || true
import re, sys, html
xml = open(sys.argv[1], encoding="utf-8", errors="replace").read()
print("    On screen (text | id | bounds):")
for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?resource-id="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="([^"]*)"', xml):
    text, rid, desc, bounds = (html.unescape(g) for g in m.groups())
    if text or desc or rid:
        print(f"      {(text or desc)[:60]!r} | {rid.split('/')[-1]} | {bounds}")
PY
}
# Why a flow lost the app: crashes, the activity in front, and the app's recent log lines.
dump_diagnostics() {
  echo "    Foreground: $(adb -s "$SERIAL" shell dumpsys activity activities 2>/dev/null | grep -m1 -E 'mResumedActivity|topResumedActivity' | tr -s ' ' | tr -d '\r')"
  local crashes
  crashes="$(adb -s "$SERIAL" logcat -d -b crash 2>/dev/null | tail -n 60)"
  if [ -n "$crashes" ]; then
    echo "    Crash buffer (last 60 lines):"
    printf '%s\n' "$crashes" | sed 's/^/      /'
    adb -s "$SERIAL" logcat -b crash -c >/dev/null 2>&1 || true
  fi
  echo "    Recent log lines for MyPhone / ActivityManager:"
  adb -s "$SERIAL" logcat -d -t 600 2>/dev/null \
    | grep -E 'com\.myphone\.dialer|AndroidRuntime|ActivityTaskManager: (START|Force)|ANR in' \
    | tail -n 30 | sed 's/^/      /' || true
}
# Each flow starts from a clean screen: awake, unlocked, notification shade closed.
reset_screen() {
  adb -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell wm dismiss-keyguard >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell cmd statusbar collapse >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
}
FLOW_FAILURES=0
mapfile -t FLOWS < <(python3 -c "import yaml;print('\n'.join(yaml.safe_load(open('.maestro/config.yaml'))['flows']))" 2>/dev/null || ls .maestro/[0-9]*.yaml | xargs -n1 basename)
for flow in "${FLOWS[@]}"; do
  name="${flow%.yaml}"
  reset_screen
  if maestro --platform android --udid "$SERIAL" test \
      -e "TODAY_MMDD=$TODAY_MMDD" \
      --format=JUNIT \
      --output="$MAESTRO_DIR/junit_${name}.xml" \
      --no-ansi \
      ".maestro/$flow"; then
    echo "    PASSED $name"
  else
    echo "    FAILED $name"
    FLOW_FAILURES=$((FLOW_FAILURES + 1))
    dump_screen "$name"
    dump_diagnostics
  fi
done
adb -s "$SERIAL" shell dumpsys gfxinfo com.myphone.dialer > "$REPORT_DIR/gfxinfo.txt" 2>/dev/null || true
kill "$STRICTMODE_PID" >/dev/null 2>&1 || true
# The R8 mapping of the APK under test (E2E_R8_MAPPING, or the local e2e build's) turns shrunk names
# back into source names.
R8_MAPPING="${E2E_R8_MAPPING:-app/build/outputs/mapping/e2e/mapping.txt}"
python3 scripts/e2e_perf_report.py "$REPORT_DIR/strictmode.txt" "$REPORT_DIR/gfxinfo.txt" "$R8_MAPPING" || true

if (( FLOW_FAILURES > 0 )); then
  # Keep going: the live call checks below test call handling on the device even when a UI flow
  # failed (they only need flows 02 and 03's contact and block rule). The run still fails at the end.
  echo "ERROR: $FLOW_FAILURES Maestro flow(s) failed; running the live call checks anyway" >&2
fi

echo "==> Running Live Virtual GSM Cellular Modem, AlarmManager & Telecom Integration Checks..."

# 1. Blocked 140* telemarketer incoming call (created in 03_delivery_pass_and_spam_rules.yaml)
echo "==> [GSM Test 1] Incoming +911409998888 must be blocked by 140* and must NOT emit Follow-Up card..."
INCOMING_BEFORE="$(incoming_count)"
adb -s "$SERIAL" emu gsm call +911409998888
# Wait until Telecom has actually seen the call, so "not ringing" below really means blocked.
if ! wait_until 30 call_seen 1409998888; then
  echo "ERROR: Telecom never registered the incoming test call +911409998888" >&2
  echo "    Emulator modem calls: $(adb -s "$SERIAL" emu gsm list 2>&1 | tr '\r\n' '  ')" >&2
  echo "    Latest call log rows:" >&2
  adb -s "$SERIAL" shell content query --uri content://call_log/calls --projection number:type:date 2>&1 | tail -n 5 | sed 's/^/      /' >&2
  echo "    Telecom (last 40 lines):" >&2
  adb -s "$SERIAL" shell dumpsys telecom 2>&1 | grep -iE "call|1409|screen" | tail -n 40 | sed 's/^/      /' >&2
  dump_diagnostics
  exit 1
fi
sleep 2
adb -s "$SERIAL" shell dumpsys telecom > "$REPORT_DIR/telecom_blocked.txt" 2>/dev/null || true
if grep -E "Call\{" "$REPORT_DIR/telecom_blocked.txt" | grep -qiE "RINGING|ACTIVE"; then
  echo "ERROR: Expected +911409998888 to be blocked, but active/ringing call still present!" >&2
  adb -s "$SERIAL" emu gsm cancel +911409998888 >/dev/null 2>&1 || true
  exit 1
fi
adb -s "$SERIAL" emu gsm cancel +911409998888 >/dev/null 2>&1 || true
sleep 1
# Open Recents explicitly: the app reopens on the last tab used (a flow may have left Contacts open).
adb -s "$SERIAL" shell am start -W -n com.myphone.dialer/.MainActivity --es extra_open_tab RECENTS >/dev/null 2>&1 || true
sleep 2
adb -s "$SERIAL" shell "uiautomator dump /sdcard/ui_after_blocked.xml >/dev/null 2>&1 && cat /sdcard/ui_after_blocked.xml" > "$REPORT_DIR/ui_after_blocked.xml" 2>/dev/null || true
adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/after_blocked_call.png"
if ! grep -q "<hierarchy" "$REPORT_DIR/ui_after_blocked.xml"; then
  echo "ERROR: Failed to dump UI hierarchy after blocked call!" >&2
  exit 1
fi
# Recents shows numbers spaced ("+91 140999 8888"): match the digits with spacing removed.
tr -d ' \302\240' < "$REPORT_DIR/ui_after_blocked.xml" > "$REPORT_DIR/ui_after_blocked_nospace.xml" || true
if grep -qE "Followupwith.*1409998888" "$REPORT_DIR/ui_after_blocked_nospace.xml"; then
  echo "ERROR: Blocked/spam call +911409998888 leaked a Post-Call Follow-Up card!" >&2
  exit 1
fi
if ! grep -qE "Blocked by pattern 140\*" "$REPORT_DIR/ui_after_blocked.xml" || ! grep -q "1409998888" "$REPORT_DIR/ui_after_blocked_nospace.xml"; then
  echo "ERROR: Expected 'Blocked by pattern 140*' entry for +911409998888 in Recents!" >&2
  dump_screen "after_blocked_call"
  exit 1
fi

# 2. Allowed incoming call from saved contact Khushnaz E2E (+919811122233)
echo "==> [GSM Test 2] Incoming saved-contact call should bind InCallService & InCallActivity..."
adb -s "$SERIAL" emu gsm call +919811122233
wait_until 20 incall_visible || true
adb -s "$SERIAL" shell dumpsys telecom > "$REPORT_DIR/telecom_ringing.txt" 2>/dev/null || true
adb -s "$SERIAL" shell dumpsys window windows > "$REPORT_DIR/window_ringing.txt" 2>/dev/null || true
adb -s "$SERIAL" shell "uiautomator dump /sdcard/ui_ringing.xml >/dev/null 2>&1 && cat /sdcard/ui_ringing.xml" > "$REPORT_DIR/ui_ringing.xml" 2>/dev/null || true
adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/incoming_call.png"

if ! grep -qiE "InCallActivity|PhoneInCallService|Swipe right to answer|9811122233" \
  "$REPORT_DIR/window_ringing.txt" "$REPORT_DIR/telecom_ringing.txt" "$REPORT_DIR/ui_ringing.xml"; then
  echo "ERROR: InCallActivity / PhoneInCallService did not activate for incoming saved-contact call!" >&2
  adb -s "$SERIAL" emu gsm cancel +919811122233 >/dev/null 2>&1 || true
  exit 1
fi
adb -s "$SERIAL" emu gsm cancel +919811122233 >/dev/null 2>&1 || true
sleep 2

# 3. Outgoing call via ACTION_CALL
echo "==> [GSM Test 3] Outgoing call via ACTION_CALL should launch InCallScreen and emit Follow-Up card..."
adb -s "$SERIAL" shell am start -a android.intent.action.CALL -d tel:+919822233344
wait_until 20 incall_visible || true
adb -s "$SERIAL" shell dumpsys window windows > "$REPORT_DIR/window_outgoing.txt" 2>/dev/null || true
adb -s "$SERIAL" shell dumpsys telecom > "$REPORT_DIR/telecom_outgoing.txt" 2>/dev/null || true
adb -s "$SERIAL" shell "uiautomator dump /sdcard/ui_outgoing.xml >/dev/null 2>&1 && cat /sdcard/ui_outgoing.xml" > "$REPORT_DIR/ui_outgoing.xml" 2>/dev/null || true
adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/outgoing_call.png"

if ! grep -qiE "InCallActivity|9822233344|PhoneInCallService|Follow up with" \
  "$REPORT_DIR/window_outgoing.txt" "$REPORT_DIR/telecom_outgoing.txt" "$REPORT_DIR/ui_outgoing.xml"; then
  echo "ERROR: Outgoing call did not route to MyPhone InCallActivity/Telecom!" >&2
  adb -s "$SERIAL" shell input keyevent KEYCODE_ENDCALL >/dev/null 2>&1 || true
  exit 1
fi
adb -s "$SERIAL" emu gsm cancel +919822233344 >/dev/null 2>&1 || true
adb -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb -s "$SERIAL" shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

# 3b. Single-tap Recents delete must remove BOTH OS CallLog.Calls and deduplicated local_call_logs twin
echo "==> [GSM Test 3b] Deleting fresh live outgoing call +919877766655 ONCE in Recents must remove it permanently..."
adb -s "$SERIAL" shell am start -a android.intent.action.CALL -d tel:+919877766655 >/dev/null 2>&1 || true
sleep 2
adb -s "$SERIAL" emu gsm cancel +919877766655 >/dev/null 2>&1 || true
sleep 3
adb -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb -s "$SERIAL" shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb -s "$SERIAL" shell am start -W -n com.myphone.dialer/.MainActivity >/dev/null 2>&1 || true
sleep 2
maestro --platform android --udid "$SERIAL" test --no-ansi scripts/maestro_post_gsm_delete_once.yaml
adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/after_single_delete.png"

# 3c. "Send to contact" share target: text shared from another app opens MyPhone's recipient picker.
echo "==> [Share Test] Sharing text to MyPhone's \"Send to contact\" must open the recipient picker..."
adb -s "$SERIAL" shell am start -W -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "E2E-shared-address" -n com.myphone.dialer/.SendToContactActivity >/dev/null 2>&1 || true
# (No spaces in the text: adb shell splits arguments again on the device.)
if ! wait_until 15 screen_contains "E2E-shared-address"; then
  echo "ERROR: Sharing text to Send to contact did not open MyPhone's recipient picker!" >&2
  dump_screen "share_send_to_contact"
  dump_diagnostics
  exit 1
fi
adb -s "$SERIAL" shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
sleep 1

# 4. OS AlarmManager check for Callback Reminder scheduled in Flow 04 (without Calendar)
echo "==> [OS Test 4] Verifying Callback Reminder AlarmManager registration..."
adb -s "$SERIAL" shell dumpsys alarm > "$REPORT_DIR/alarm_dump.txt" 2>/dev/null || true
if ! grep -qE "TRIGGER_CALLBACK_REMINDER" "$REPORT_DIR/alarm_dump.txt"; then
  echo "ERROR: Expected TRIGGER_CALLBACK_REMINDER alarm registered for com.myphone.dialer in dumpsys alarm!" >&2
  exit 1
fi

# 5. Zero crash check in crash buffer
echo "==> [OS Test 5] Checking logcat crash buffer..."
adb -s "$SERIAL" logcat -d -b crash > "$REPORT_DIR/crash_log.txt" 2>/dev/null || true
if grep -q "com.myphone.dialer" "$REPORT_DIR/crash_log.txt"; then
  echo "ERROR: Crash detected in logcat for com.myphone.dialer!" >&2
  cat "$REPORT_DIR/crash_log.txt" >&2
  exit 1
fi

if (( FLOW_FAILURES > 0 )); then
  echo "==> Live call checks PASSED, but $FLOW_FAILURES Maestro flow(s) failed (see above)." >&2
  exit 1
fi
echo "==> Headless E2E Regression Suite PASSED! Reports: $MAESTRO_DIR/junit.xml & $REPORT_DIR/*.png"
