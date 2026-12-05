#!/usr/bin/env bash
set -euo pipefail

# Unattended headless Android emulator runner for AI/CI workflows.
# Usage:
#   android-headless-runner [--avd <name> | --atd | --compact] -- <command...>

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
export PATH="$HOME/.local/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
export MAESTRO_CLI_NO_ANALYTICS=1
export MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED=true

AVD="agent_phone"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --avd)
      AVD="${2:?Missing AVD name after --avd}"
      shift 2
      ;;
    --atd)
      AVD="agent_atd_phone"
      shift
      ;;
    --compact)
      AVD="agent_small_phone"
      shift
      ;;
    --)
      shift
      break
      ;;
    -h|--help)
      echo "Usage: android-headless-runner [--avd <name> | --atd | --compact] -- <command...>"
      exit 0
      ;;
    *)
      break
      ;;
  esac
done

if [[ $# -eq 0 ]]; then
  echo "ERROR: Missing command to run. Usage: android-headless-runner [--avd <name> | --atd] -- <command...>" >&2
  exit 2
fi

STARTED_EMULATOR=0
EMU_PID=""
SERIAL=""

LOCK_FILE="/tmp/android-headless-runner.lock"
exec 9>"$LOCK_FILE"
if command -v flock >/dev/null 2>&1; then
  echo "==> Waiting for exclusive emulator runner lock ($LOCK_FILE)..."
  flock -w 600 9 || {
    echo "ERROR: Timed out waiting for $LOCK_FILE" >&2
    exit 1
  }
fi

# Wait if any other session's unlocked foreign AVD is currently running so Maestro TCP 7001 does not collide
FOREIGN_DEADLINE=$((SECONDS + 180))
while [[ $SECONDS -lt $FOREIGN_DEADLINE ]]; do
  FOREIGN_FOUND=""
  for candidate in $(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ { print $1 }'); do
    CAND_AVD="$(adb -s "$candidate" emu avd name 2>/dev/null | head -n 1 | tr -d '\r\n' || true)"
    if [[ "$CAND_AVD" != "$AVD" ]]; then
      FOREIGN_FOUND="$candidate ($CAND_AVD)"
      break
    fi
  done
  if [[ -z "$FOREIGN_FOUND" ]]; then
    break
  fi
  echo "==> Waiting for active foreign emulator $FOREIGN_FOUND to finish..."
  sleep 5
done

cleanup() {
  local exit_code=$?
  if [[ "$STARTED_EMULATOR" -eq 1 ]]; then
    if [[ -n "$SERIAL" ]]; then
      adb -s "$SERIAL" emu kill >/dev/null 2>&1 || true
    fi
    if [[ -n "$EMU_PID" ]] && kill -0 "$EMU_PID" >/dev/null 2>&1; then
      for _ in $(seq 1 10); do
        if ! kill -0 "$EMU_PID" >/dev/null 2>&1; then
          break
        fi
        sleep 1
      done
      if kill -0 "$EMU_PID" >/dev/null 2>&1; then
        kill "$EMU_PID" >/dev/null 2>&1 || true
      fi
    fi
  fi
  exit "$exit_code"
}
trap cleanup EXIT INT TERM

# Check if the requested AVD is already online and fully booted
EXISTING_SERIAL=""
for candidate in $(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2 == "device" { print $1 }'); do
  CAND_AVD="$(adb -s "$candidate" emu avd name 2>/dev/null | head -n 1 | tr -d '\r\n' || true)"
  CAND_BOOT="$(adb -s "$candidate" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n' || true)"
  if [[ "$CAND_AVD" == "$AVD" && "$CAND_BOOT" == "1" ]]; then
    EXISTING_SERIAL="$candidate"
    break
  fi
done
if [[ -n "$EXISTING_SERIAL" ]]; then
  SERIAL="$EXISTING_SERIAL"
  echo "==> Reusing running emulator ($AVD): $SERIAL"
else
  # Free idle Gradle/Kotlin daemon RAM on 15 GiB hosts before booting QEMU/KVM
  MEM_AVAIL_MIB="$(awk '/^MemAvailable:/ { printf "%d", $2 / 1024 }' /proc/meminfo 2>/dev/null || echo 0)"
  if [[ "$MEM_AVAIL_MIB" -lt 6000 ]]; then
    echo "==> Available RAM is ${MEM_AVAIL_MIB} MiB (< 6000 MiB); stopping idle Gradle daemons..."
    if [[ -x ./gradlew ]]; then
      ./gradlew --stop >/dev/null 2>&1 || true
    fi
    pkill -f 'org.gradle.launcher.daemon.bootstrap.GradleDaemon' >/dev/null 2>&1 || true
    sleep 2
  fi

  LOG_FILE="/tmp/emulator-${AVD}.log"
  echo "==> Starting headless emulator '$AVD' (log: $LOG_FILE)..."
  emulator -avd "$AVD" \
    -no-window \
    -no-audio \
    -no-boot-anim \
    -no-snapshot-save \
    -gpu swiftshader_indirect \
    -memory 2048 \
    >"$LOG_FILE" 2>&1 &
  EMU_PID=$!
  STARTED_EMULATOR=1

  # Wait up to 150s for OUR emulator's ADB serial & full Android boot
  EXISTING_BEFORE="$(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ { print $1 }')"
  DEADLINE=$((SECONDS + 150))
  while [[ $SECONDS -lt $DEADLINE ]]; do
    if ! kill -0 "$EMU_PID" >/dev/null 2>&1; then
      echo "ERROR: Emulator process exited prematurely. Last log lines:" >&2
      tail -n 40 "$LOG_FILE" >&2 || true
      exit 1
    fi

    if [[ -z "$SERIAL" ]]; then
      for candidate in $(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2 == "device" { print $1 }'); do
        if ! printf '%s\n' "$EXISTING_BEFORE" | grep -qx "$candidate"; then
          CAND_AVD="$(adb -s "$candidate" emu avd name 2>/dev/null | head -n 1 | tr -d '\r\n' || true)"
          if [[ -z "$CAND_AVD" || "$CAND_AVD" == "$AVD" ]]; then
            SERIAL="$candidate"
            break
          fi
        fi
      done
    fi

    if [[ -n "$SERIAL" ]]; then
      BOOT_COMPLETED="$(adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n' || true)"
      if [[ "$BOOT_COMPLETED" == "1" ]] && adb -s "$SERIAL" shell settings list system >/dev/null 2>&1; then
        break
      fi
    fi
    sleep 2
  done

  if [[ -z "$SERIAL" ]]; then
    echo "ERROR: Timed out waiting for emulator ADB serial ($AVD)." >&2
    tail -n 40 "$LOG_FILE" >&2 || true
    exit 1
  fi

  BOOT_COMPLETED="$(adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n' || true)"
  if [[ "$BOOT_COMPLETED" != "1" ]]; then
    echo "ERROR: Timed out waiting for sys.boot_completed=1 on $SERIAL." >&2
    tail -n 40 "$LOG_FILE" >&2 || true
    exit 1
  fi
fi

# Configure deterministic zero-flake UI state
adb -s "$SERIAL" shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb -s "$SERIAL" shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
adb -s "$SERIAL" shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
adb -s "$SERIAL" shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true
adb -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true

# Clear any lingering ANR/crash system dialog if present
if adb -s "$SERIAL" shell dumpsys window windows 2>/dev/null | grep -qiE "Application Not Responding|isn't responding|keeps stopping"; then
  adb -s "$SERIAL" shell input keyevent KEYCODE_ENTER >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
fi

export ANDROID_SERIAL="$SERIAL"
export ANDROID_E2E_INSIDE_RUNNER=1

echo "==> Running command on $SERIAL ($AVD)..."
"$@"
