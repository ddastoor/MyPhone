#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ ! -f version.properties ]]; then
  echo "ERROR: version.properties not found in $ROOT_DIR" >&2
  exit 1
fi

VERSION_NAME="$(grep -E '^VERSION_NAME=' version.properties | cut -d= -f2- | tr -d '[:space:]')"
VERSION_CODE="$(grep -E '^VERSION_CODE=' version.properties | cut -d= -f2- | tr -d '[:space:]')"

if [[ -z "$VERSION_NAME" || -z "$VERSION_CODE" ]]; then
  echo "ERROR: VERSION_NAME or VERSION_CODE missing in version.properties" >&2
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
BUILD_TOOLS_DIR="$(find "$SDK_ROOT/build-tools" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)"
if [[ -z "$BUILD_TOOLS_DIR" ]]; then
  echo "ERROR: No Android build-tools found under $SDK_ROOT/build-tools" >&2
  exit 1
fi

ZIPALIGN="$BUILD_TOOLS_DIR/zipalign"
APKSIGNER="$BUILD_TOOLS_DIR/apksigner"
AAPT2="$BUILD_TOOLS_DIR/aapt2"

echo "==> Building & testing version v${VERSION_NAME} (code ${VERSION_CODE})..."
./gradlew testDebugUnitTest assembleRelease

RAW_APK="app/build/outputs/apk/release/app-release.apk"
if [[ ! -f "$RAW_APK" ]]; then
  RAW_APK="app/build/outputs/apk/release/app-release-unsigned.apk"
fi
if [[ ! -f "$RAW_APK" ]]; then
  echo "ERROR: Release APK not found under app/build/outputs/apk/release/" >&2
  exit 1
fi

mkdir -p dist
OUT_APK="dist/MyPhone-v${VERSION_NAME}.apk"

"$ZIPALIGN" -f -P 16 4 "$RAW_APK" "$OUT_APK"

KEYSTORE_PATH="${MYPHONE_KEYSTORE:-keystore/myphone-private.jks}"
if [[ -f "$KEYSTORE_PATH" ]]; then
  "$APKSIGNER" sign \
    --ks "$KEYSTORE_PATH" \
    --ks-key-alias "${MYPHONE_KEY_ALIAS:-myphone}" \
    --ks-pass "pass:${MYPHONE_KEYSTORE_PASS:-myphone-private-pass}" \
    --key-pass "pass:${MYPHONE_KEY_PASS:-myphone-private-pass}" \
    --min-sdk-version 24 \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    "$OUT_APK"
elif [[ -f "$HOME/.android/debug.keystore" ]]; then
  # No release key here (releases are signed only by .github/workflows/release.yml): sign this local
  # verification copy with the Android debug key so alignment/version/signature checks still run.
  echo "WARNING: Release keystore not found; signing this LOCAL VERIFICATION build with the debug key. Never distribute it."
  "$APKSIGNER" sign \
    --ks "$HOME/.android/debug.keystore" \
    --ks-key-alias androiddebugkey \
    --ks-pass pass:android \
    --key-pass pass:android \
    --min-sdk-version 24 \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    "$OUT_APK"
else
  echo "WARNING: Keystore not found at $KEYSTORE_PATH; skipping re-sign."
fi

cp "$OUT_APK" "MyPhone-installable.apk"

FULL_BADGING="$("$AAPT2" dump badging "$OUT_APK")"
BADGING="$(printf '%s\n' "$FULL_BADGING" | awk 'NR<=5')"
echo "$BADGING"
if ! printf '%s\n' "$BADGING" | grep -q "versionCode='${VERSION_CODE}'" || ! printf '%s\n' "$BADGING" | grep -q "versionName='${VERSION_NAME}'"; then
  echo "ERROR: APK metadata does not match version.properties ($VERSION_NAME / $VERSION_CODE)!" >&2
  exit 1
fi

VERIFY_OUT="$("$APKSIGNER" verify --min-sdk-version 21 --verbose "$OUT_APK")"
printf '%s\n' "$VERIFY_OUT" | awk 'NR<=8'
"$ZIPALIGN" -c -P 16 4 "$OUT_APK"

SHA256="$(sha256sum "$OUT_APK" | awk '{print $1}')"
echo "==> Verified $OUT_APK (SHA-256: $SHA256)"

SKIP_E2E=0
PUBLISH=0
for arg in "$@"; do
  case "$arg" in
    --skip-e2e) SKIP_E2E=1 ;;
    --publish) PUBLISH=1 ;;
  esac
done

if [[ "$SKIP_E2E" -eq 0 ]]; then
  echo "==> Running unattended headless emulator E2E regression suite on $OUT_APK..."
  ./scripts/run-e2e-regression.sh "$OUT_APK"
fi

if [[ "$PUBLISH" -eq 1 ]]; then
  TAG="v${VERSION_NAME}"
  echo "==> Tagging $TAG; .github/workflows/release.yml builds, signs with the MyPhone release key and publishes it."
  echo "    (The APK built here is only a local verification build and is never uploaded.)"
  git tag -a "$TAG" -m "Release $TAG"
  git push origin "$TAG"
fi
