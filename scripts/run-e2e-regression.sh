#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

export PATH="$HOME/.local/bin:${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools:${ANDROID_HOME:-$HOME/Android/Sdk}/emulator:$PATH"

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

adb -s "$SERIAL" logcat -c

TODAY_MMDD="$(date +%m-%d)"
echo "==> Running Maestro E2E regression flows (TODAY_MMDD=$TODAY_MMDD)..."
maestro --platform android --udid "$SERIAL" test \
  -e "TODAY_MMDD=$TODAY_MMDD" \
  --format=JUNIT \
  --output="$MAESTRO_DIR/junit.xml" \
  --no-ansi \
  .maestro/

echo "==> Running Live Virtual GSM Cellular Modem & Telecom Integration Checks..."

# 1. Blocked 140* telemarketer incoming call (created in 03_delivery_pass_and_spam_rules.yaml)
echo "==> [GSM Test 1] Incoming 140* call should be screened & blocked..."
adb -s "$SERIAL" emu gsm call +911409998888
sleep 3
TELECOM_BLOCKED="$(adb -s "$SERIAL" shell dumpsys telecom)"
if printf '%s\n' "$TELECOM_BLOCKED" | grep -E "Call\{" | grep -qiE "RINGING|ACTIVE"; then
  echo "ERROR: Expected +911409998888 to be blocked, but active/ringing call still present!" >&2
  adb -s "$SERIAL" emu gsm cancel +911409998888 >/dev/null 2>&1 || true
  exit 1
fi
adb -s "$SERIAL" emu gsm cancel +911409998888 >/dev/null 2>&1 || true

# 2. Allowed incoming call from saved contact Khushnaz E2E (+919811122233)
echo "==> [GSM Test 2] Incoming saved-contact call should bind InCallService & InCallActivity..."
adb -s "$SERIAL" emu gsm call +919811122233
sleep 3
TELECOM_RINGING="$(adb -s "$SERIAL" shell dumpsys telecom 2>/dev/null || true)"
WINDOW_RINGING="$(adb -s "$SERIAL" shell dumpsys window windows 2>/dev/null || true)"
UI_RINGING="$(adb -s "$SERIAL" shell uiautomator dump /dev/tty 2>/dev/null || true)"
adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/incoming_call.png"

if ! printf '%s\n%s\n%s\n' "$WINDOW_RINGING" "$TELECOM_RINGING" "$UI_RINGING" | grep -qiE "InCallActivity|PhoneInCallService|Swipe right to answer|9811122233"; then
  echo "ERROR: InCallActivity / PhoneInCallService did not activate for incoming saved-contact call!" >&2
  printf '--- WINDOW ---\n%s\n--- TELECOM ---\n%s\n' "$WINDOW_RINGING" "$TELECOM_RINGING" | head -n 60 >&2
  adb -s "$SERIAL" emu gsm cancel +919811122233 >/dev/null 2>&1 || true
  exit 1
fi
adb -s "$SERIAL" emu gsm cancel +919811122233 >/dev/null 2>&1 || true
sleep 2

# 3. Outgoing call via ACTION_CALL
echo "==> [GSM Test 3] Outgoing call via ACTION_CALL should launch InCallScreen..."
adb -s "$SERIAL" shell am start -a android.intent.action.CALL -d tel:+919822233344
sleep 3
WINDOW_OUTGOING="$(adb -s "$SERIAL" shell dumpsys window windows 2>/dev/null || true)"
TELECOM_OUTGOING="$(adb -s "$SERIAL" shell dumpsys telecom 2>/dev/null || true)"
UI_OUTGOING="$(adb -s "$SERIAL" shell uiautomator dump /dev/tty 2>/dev/null || true)"
adb -s "$SERIAL" exec-out screencap -p > "$REPORT_DIR/outgoing_call.png"

if ! printf '%s\n%s\n%s\n' "$WINDOW_OUTGOING" "$TELECOM_OUTGOING" "$UI_OUTGOING" | grep -qiE "InCallActivity|9822233344|PhoneInCallService"; then
  echo "ERROR: Outgoing call did not route to MyPhone InCallActivity/Telecom!" >&2
  printf '--- WINDOW ---\n%s\n--- TELECOM ---\n%s\n' "$WINDOW_OUTGOING" "$TELECOM_OUTGOING" | head -n 60 >&2
  adb -s "$SERIAL" shell input keyevent KEYCODE_ENDCALL >/dev/null 2>&1 || true
  exit 1
fi
adb -s "$SERIAL" shell input keyevent KEYCODE_ENDCALL >/dev/null 2>&1 || true
adb -s "$SERIAL" emu gsm cancel +919822233344 >/dev/null 2>&1 || true
sleep 1

# 4. Zero crash check in crash buffer
echo "==> Checking logcat crash buffer..."
CRASH_LOG="$(adb -s "$SERIAL" logcat -d -b crash)"
if printf '%s\n' "$CRASH_LOG" | grep -q "com.myphone.dialer"; then
  echo "ERROR: Crash detected in logcat for com.myphone.dialer!" >&2
  printf '%s\n' "$CRASH_LOG" >&2
  exit 1
fi

echo "==> Headless E2E Regression Suite PASSED! Reports: $MAESTRO_DIR/junit.xml & $REPORT_DIR/*.png"
