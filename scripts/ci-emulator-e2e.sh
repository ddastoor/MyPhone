#!/usr/bin/env bash
# Runs on a booted emulator (GitHub Actions: reactivecircus/android-emulator-runner).
# 1. On-device instrumented tests (database, system UI).
# 2. Maestro UI flows + live GSM / Telecom / AlarmManager checks (scripts/run-e2e-regression.sh).
# Both always run; failures are printed in full (test names, messages, on-screen elements) because the
# log is the one report every reviewer can read. Exit status is non-zero if anything failed.
# Usage: scripts/ci-emulator-e2e.sh [font_scale]
set -uo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

FONT_SCALE="${1:-1.0}"
export ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
export PATH="$HOME/.maestro/bin:$PATH"
export MAESTRO_CLI_NO_ANALYTICS=1
STATUS=0

echo "==> Device: $(adb -s "$ANDROID_SERIAL" shell getprop ro.product.model | tr -d '\r') API $(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tr -d '\r'), font scale $FONT_SCALE"
adb -s "$ANDROID_SERIAL" shell settings put system font_scale "$FONT_SCALE"
adb -s "$ANDROID_SERIAL" shell wm size | tr -d '\r'
adb -s "$ANDROID_SERIAL" shell wm density | tr -d '\r'

echo "==> Instrumented tests"
if ! ./gradlew --no-daemon --stacktrace connectedDebugAndroidTest; then
  STATUS=1
  echo "==> Instrumented test failures:"
  python3 - <<'PY'
import glob, html, re
for f in glob.glob("app/build/outputs/androidTest-results/connected/**/*.xml", recursive=True):
    s = open(f, encoding="utf-8", errors="replace").read()
    for m in re.finditer(r'<testcase name="([^"]+)" classname="([^"]+)"[^>]*>\s*<failure[^>]*>(.*?)</failure>', s, re.S):
        print(f"  FAILED {m.group(2)}.{m.group(1)}")
        for line in html.unescape(m.group(3)).splitlines()[:12]:
            print("     " + line)
PY
fi

echo "==> Maestro flows and live Telecom checks"
# The R8-optimized release code (what users install), signed with the debug key; it also logs
# StrictMode so the run can report main-thread disk access.
./gradlew --no-daemon assembleE2e || STATUS=1
ANDROID_E2E_INSIDE_RUNNER=1 ./scripts/run-e2e-regression.sh app/build/outputs/apk/e2e/app-e2e.apk || STATUS=1

exit $STATUS
