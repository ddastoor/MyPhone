#!/usr/bin/env bash
# Runs on a booted emulator (GitHub Actions: reactivecircus/android-emulator-runner).
# 1. On-device instrumented tests (database, system UI).
# 2. Maestro UI flows + live GSM / Telecom / AlarmManager checks (scripts/run-e2e-regression.sh).
# Usage: scripts/ci-emulator-e2e.sh [font_scale]
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

FONT_SCALE="${1:-1.0}"
export ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
export PATH="$HOME/.maestro/bin:$PATH"
export MAESTRO_CLI_NO_ANALYTICS=1

echo "==> Device: $(adb -s "$ANDROID_SERIAL" shell getprop ro.product.model | tr -d '\r') API $(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tr -d '\r'), font scale $FONT_SCALE"
adb -s "$ANDROID_SERIAL" shell settings put system font_scale "$FONT_SCALE"
adb -s "$ANDROID_SERIAL" shell wm size | tr -d '\r'
adb -s "$ANDROID_SERIAL" shell wm density | tr -d '\r'

echo "==> Instrumented tests"
./gradlew --no-daemon --stacktrace connectedDebugAndroidTest

echo "==> Maestro flows and live Telecom checks"
./gradlew --no-daemon assembleDebug
ANDROID_E2E_INSIDE_RUNNER=1 ./scripts/run-e2e-regression.sh app/build/outputs/apk/debug/app-debug.apk
