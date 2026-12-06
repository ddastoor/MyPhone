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
4. **Tag & Publish GitHub Release:**
   - Create and push annotated tag `v<VERSION_NAME>` (`git tag -a v<VERSION_NAME> -m "Release v<VERSION_NAME>" && git push origin v<VERSION_NAME>`).
   - Publish the GitHub Release attaching `dist/MyPhone-v<VERSION_NAME>.apk` (`gh release create v<VERSION_NAME> dist/MyPhone-v<VERSION_NAME>.apk --repo ddastoor/MyPhone --title "Phone v<VERSION_NAME>" --notes "..."`), including release highlights and the APK SHA-256 checksum.
   - Verify the live release and uploaded APK asset with `gh release view v<VERSION_NAME> --repo ddastoor/MyPhone --json tagName,name,url,assets`.

## Testing Strategy Reference

- See [`docs/testing.md`](./docs/testing.md) for the complete testing pyramid, JaCoCo coverage report command, Roborazzi screenshot paths, instrumented SQLite tests, and headless Maestro E2E runner commands.
