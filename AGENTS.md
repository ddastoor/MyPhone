# MyPhone Workspace Rules

## Automatic Commit, Push & GitHub Release After Changes

Whenever you complete a code, UI, resource, build, or behavior change in this project (`/home/dastoor/Projects/MyPhone`), automatically test, commit, push, and publish a new GitHub Release without waiting to be asked — unless the user explicitly asks not to commit/release yet, the edit only updates `AGENTS.md` itself (commit and push without cutting a new APK release), or the request is read-only (questions, explanations, or unapproved `/learn` / plan reviews).

### Required Release Sequence
1. **Bump Synced Version (`version.properties`):**
   - Increment `VERSION_CODE` by `1` in `version.properties`.
   - Bump `VERSION_NAME` using semantic versioning (`x.Y.0` for new features/enhancements, `x.y.Z` for bug fixes/small tweaks, unless the user specifies a version).
   - Keep version references in `README.md` (and any test count note if tests were added/removed) synced with `VERSION_NAME`. `BuildConfig.VERSION_NAME` must remain displayed on the main screen badge and in Settings → About.
2. **Test, Build, Align & Sign APK (Discretionary Full Regression Suite):**
   - Run targeted tests (`./gradlew testDebugUnitTest --tests "..."`) for routine changes, or the full JVM test suite + Roborazzi screenshots when broad risk warrants it, then build and verify the APK (`./scripts/publish-release.sh --skip-e2e` by default):
     - Confirm targeted/executed tests and `assembleRelease` pass cleanly, and `dist/MyPhone-v<VERSION_NAME>.apk` matches `versionCode` and `versionName` via `aapt2`, passes 16 KB `zipalign`, and verifies v1/v2/v3 signatures via `apksigner`.
     - **Full Regression & Headless E2E Suite at Your Discretion:** Only run the full headless `agent_phone` KVM emulator E2E regression suite (`./scripts/publish-release.sh` without `--skip-e2e`, or `./scripts/run-e2e-regression.sh dist/MyPhone-v<VERSION_NAME>.apk`) when you judge risk genuinely warrants it (e.g., high-risk Telecom / `InCallService` / `CallScreeningService`, manifest/role/permission, `AlarmManager`, DB migration, or broad multi-screen changes) or when explicitly requested by the user — not on every single change.
   - Stop and fix any failure; never commit or publish a broken build.
3. **Stage, Commit & Push (`main`):**
   - Verify `git status --short` never stages `keystore/`, `local.properties`, `*.apk`, `*.idsig`, or `dist/`.
   - Commit all relevant source, test, `version.properties`, and doc changes with a concise commit message and run `git push origin main`.
4. **Tag & Publish GitHub Release (signed only by GitHub Actions):**
   - Releases are signed with the MyPhone release key that `.github/workflows/release.yml` created on its first run and keeps encrypted in the repo (`signing/myphone-release.p12.gpg`, unlocked by the `MYPHONE_SIGNING_PASSPHRASE` repository secret). Never publish an APK signed any other way (e.g. with an old local `keystore/`): Android refuses to install it over the released app.
   - Put the release highlights in `release-notes/v<VERSION_NAME>.md` and commit it with the version bump.
   - Start the release either by pushing the annotated tag `v<VERSION_NAME>` (`git tag -a v<VERSION_NAME> -F release-notes/v<VERSION_NAME>.md && git push origin v<VERSION_NAME>`, or `./scripts/publish-release.sh --publish`), or, where tag pushes are not allowed (cloud sessions), with **Actions > Signed Release > Run workflow** on `main` (`https://github.com/ddastoor/MyPhone/actions/workflows/release.yml`), which creates the tag itself.
   - The workflow tests, builds, signs, checks alignment/signatures and publishes the release with the APK and signing-certificate SHA-256s. Watch the run and verify the live release and asset afterwards (`gh api repos/ddastoor/MyPhone/releases/tags/v<VERSION_NAME>`).

## Mandatory UI, Geometry & Headless Visual Verification Standards

Whenever adding or modifying any Compose screen, dialog, bottom sheet, or Telecom/Recents/Contacts UI flow in MyPhone:

1. **Stress Layout & Hard Geometry Assertions (Never Rely on Smoke `assertIsDisplayed` Alone):**
   - Test new or changed UI under **realistic worst-case content** (e.g., long wrapped text, 2-part/long SMS counters, 8+ talking points + full Call Context Card) across **tall (`w411dp-h914dp`), compact (`w360dp-h640dp`), and large-font (`fontScale = 1.3f`)** viewports.
   - Assert hard layout invariants via `getBoundsInRoot()` / `getUnclippedBoundsInRoot()`:
     - Critical bottom actions (like the In-Call Red Hang-Up FAB) must NEVER be squished or clipped (`height >= 60.dp`, `unclippedHeight - visibleHeight <= 2.dp`, `bottom <= rootBounds.bottom`).
     - Horizontal pill/action buttons (like `"Re-dictate"`) must maintain horizontal aspect ratio (`width > height * 2f`) and never wrap into vertical single-letter columns.
     - Scrollable containers must genuinely scroll to reach the last item (e.g., `performScrollTo().assertIsDisplayed()`).
     - Dialogs with `OutlinedTextField` + action rows should use explicit width (`DialogProperties(usePlatformDefaultWidth = false)` + horizontal padding) to prevent cramped gutters and layout oscillation.
2. **Mandatory Visual Screenshot Inspection (`@GraphicsMode(NATIVE)` + `read_file`):**
   - Record/verify native Skia Roborazzi screenshots (`app/src/test/screenshots/`) for any new or substantially modified screen/dialog and **visually open and inspect the rendered `.png` files with `read_file`** before declaring the UI ready.
3. **Headless KVM Emulator E2E for Real Dual-Store & Telecom Flows:**
   - Whenever modifying Recents/Contacts OS+local dual-store persistence, `InCallScreen`/`InCallActivity`, `CallManager`, or Settings navigation, run `./scripts/run-e2e-regression.sh dist/MyPhone-v<VERSION_NAME>.apk` (covering Maestro UI flows, live GSM calls, single-tap Recents deletion across OS + SQLite stores, `dumpsys alarm`, and zero-crash `logcat`) and inspect the captured `build/reports/e2e/*.png` screenshots.

## Testing Strategy Reference

- See [`docs/testing.md`](./docs/testing.md) for the complete testing pyramid, JaCoCo coverage report command, Roborazzi screenshot paths, instrumented SQLite tests, and headless Maestro E2E runner commands.
