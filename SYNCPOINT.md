# MyPhone — End-of-Session Syncpoint

## 1. Syncpoint Metadata

- **Local Timestamp:** `2026-11-30T00:12:32+05:30`
- **UTC Timestamp:** `2026-11-29T18:42:32+00:00`
- **Host / Kernel:** `zorin-bedroom` (`Linux 7.0.0-44-generic`, user `dastoor`)
- **Workspace Path:** `/home/dastoor/Projects/MyPhone`
- **Antigravity Session:** [Session 37466b5c-caa6-46eb-a35c-530f050b55ef](conversation://37466b5c-caa6-46eb-a35c-530f050b55ef)
- **Git Branch:** `main` (`origin/main` -> `https://github.com/ddastoor/MyPhone.git`)
- **Latest Code/Release Commit Prior to Syncpoint:** `cf90b00724558ddeaf5df3f03bbfc18f418fd3de` (tag `v1.5.0`, `VERSION_CODE = 9`)
- **Local Git Stashes:** `0` (`git stash list` is empty)
- **User Syncpoint Note:** `None provided`

---

## 2. Accomplished This Session

1. **Block-Rule Backup/Restore via Android SAF File Pickers (`v1.3.0`, commit `badc60e`):**
   - Replaced clipboard export/import with `CreateDocument("application/json")` and `OpenDocument()` file pickers in `BlockedNumbersScreen.kt`, `MainViewModel.kt`, and `BlockedNumbersRepository.kt`, with overwrite truncation and stream guards (`71/71` tests passing at release).
2. **Incoming Ringtone Continuous OS Ringing Fix (`v1.3.1`, commit `6aa6b3b`):**
   - Set `android.telecom.IN_CALL_SERVICE_RINGING=false` in `AndroidManifest.xml`, removed single-play `RingtoneManager` audio from `PhoneInCallService.kt`, deleted legacy `myphone_incall_channel`, and migrated `CallNotificationManager.kt` to silent `NotificationCompat.CallStyle` channels so system Telecom `Ringer` loops ringtones reliably (`74/74` tests passing).
3. **Workspace Release Rule & Global `/update-spec` Upgrade (`aa61009`, `240d721`, global skill):**
   - Created `AGENTS.md` enforcing automatic test/build/align/sign verification, commit, push, tag, and GitHub Release after project code/UI/resource/build edits.
   - Generated initial `SPEC.md` (`240d721`), updated global `/home/dastoor/.gemini/config/skills/update-spec/SKILL.md` so incremental spec updates draft off-repo (`SPEC.proposed.md`), explain differences conceptually in plain English, and require explicit user confirmation before overwriting/committing `SPEC.md`.
4. **Pure White Call Screen & Multi-Layer Force-Dark Opt-Out (`v1.4.0` `5fa5068`, `v1.4.1` `c78139c`, spec `9f3d308`):**
   - Replaced the dark-slate `InCallScreen` surface with pure white `#FFFFFF` + dark foreground ink (`InCallOnBackground`), disabled GPU Force-Dark (`android:forceDarkAllowed="false"` in `Theme.Phone` and `Theme.Phone.InCall`, `window.decorView.isForceDarkAllowed = false`, `LocalView.current.isForceDarkAllowed = false`), pinned `ThemeMode.LIGHT` (`dynamicColor = false`) on `InCallActivity`, and added native Robolectric graphics pixel-render assertions (`87/87` tests passing).
5. **Installed App & Launcher Icon Label Rename (`v1.4.2`, commit `97fa55e`, spec `3ecc4e2`):**
   - Changed `R.string.app_name` to `MyPhone` in `app/src/main/res/values/strings.xml`, added explicit `android:label="@string/app_name"` on `.MainActivity` in `app/src/main/AndroidManifest.xml`, verified `application-label:'MyPhone'` via `aapt2 dump badging`, synced `SPEC.md` at `3ecc4e2`, and verified `88/88` tests passing.
6. **Six Offline Feature Suites Built & Released (`v1.5.0`, commit `cf90b00`):**
   - **Feature 1 — One-Tap Smart Series Blocker:** `SmartBlockPresetGenerator.kt` and `SmartSeriesBlockerDialog.kt` wired into `RecentsScreen.kt`, generating Exact, 4-digit suffix wildcard (`????`), and series prefix (`*`) presets compatible with India (`+91`, `0`-trunk STD, `140*`, `1600*`) and international E.164 codes, with live matching recent-call and saved-contact counts.
   - **Feature 2 — Optional Repeat-Caller Breakthrough & Blocking Schedule Mode:** Optional `allowRepeatCallerBreakthrough` toggle (defaults to `false`) letting repeat calls within 3 minutes (`180_000 ms`) bypass non-exact rules when enabled, plus `BlockingScheduleMode` (`STRICTLY_ALL` displaying `"Strictly All"` 24/7 by default, `NIGHT_HOURS`, `WORK_HOURS`, `CUSTOM`) in `SettingsRepository.kt`, `CallBlockingEvaluator.kt`, `BlockedNumbersScreen.kt`, and `SettingsScreen.kt`.
   - **Feature 3 — Saved IVR Action Pills:** Non-destructive `AppDatabaseHelper.kt` (`DATABASE_VERSION = 2`) `ivr_shortcuts` table managed by `IvrShortcutsRepository.kt`, editable in `ContactsScreen.kt` (`ContactDetailSheet`), and surfaced as one-tap DTMF pills on the pure white `InCallScreen.kt`.
   - **Feature 4 — Flip-to-Silence & Offline Caller ID Announcer:** Zero-permission accelerometer detector `FlipToSilenceDetector.kt` and offline `TextToSpeech` helper `CallerIdAnnouncer.kt` (`NEVER` default, `HEADSET_ONLY`, `ALWAYS`) integrated cleanly into `PhoneInCallService.kt` and `SettingsScreen.kt`.
   - **Feature 5 — In-Call Quick Scratchpad:** White-surface `Note` dialog on `InCallScreen.kt`, SQLite `call_notes` via `CallNotesRepository.kt`, inline notes/editing on `RecentsScreen.kt` and `ContactDetailSheet`, and searchable call notes in `MainPhoneScreen.kt` / `MainViewModel.kt`.
   - **Feature 6 — Speed-Dial (`2`–`9`), Offline `vCard` QR, Voicemail Playback & Smart Dual-SIM:** `SpeedDialRepository.kt` + long-press `2`–`9` in `DialpadSheet.kt` (preserving `1` voicemail and `0` `+`), pure-Kotlin zero-network ISO 18004 QR encoder `QrCodeGenerator.kt` (`VCARD 3.0`) + `"Share QR"` dialog, `VoicemailAudioPlayer.kt` real `MediaPlayer` with Speaker/Earpiece toggle and simulated scrubber fallback in `VoicemailScreen.kt`, active SIM badges on `InCallScreen.kt`/`RecentsScreen.kt`, and `PreferredSimRepository.kt` honored in `DialerCallController.kt` & `CallManager.kt`.
   - **Verification Commands Run & Passed:**
     - `./scripts/publish-release.sh` (runs `./gradlew testDebugUnitTest assembleRelease`, `zipalign -f -P 16 4`, `apksigner` v1/v2/v3, `aapt2 dump badging`).
     - Test summary: `Suites=18 Tests=119 Failures=0 Errors=0 Skipped=0`.
     - Release artifact: `dist/MyPhone-v1.5.0.apk` (`3,734,062` bytes, SHA-256 `9755f12aba190541f1966093bf4f76de772c6e326cc1bb59b6b9f1fc3189fce4`) live at `https://github.com/ddastoor/MyPhone/releases/tag/v1.5.0`.

---

## 3. Exact In-Flight State at Shutdown

- **Uncommitted Code / Partial Refactors:** None (`0` dirty workspace files prior to writing `SYNCPOINT.md` and `.syncpoint/`).
- **Failing or Pending Tests:** None (`119/119` unit and Robolectric Compose UI tests pass across all 18 suites).
- **Documentation Sync Delta Ready Next:** `SPEC.md` currently records `<!-- spec-baseline-commit: 97fa55e8aebd072ddb1a7ebe96452f84241e475f -->` (`v1.4.2`). Commit `cf90b00724558ddeaf5df3f03bbfc18f418fd3de` (`v1.5.0` Features 1–6) has not yet been synced into `SPEC.md`; invoke `/update-spec` next session to review the plain-English conceptual diff and update `SPEC.md`.
- **Running Background Processes Stopped:**
  - Stopped Gradle `9.1.0` daemon (`PID 7964`) cleanly via `./gradlew --stop`; `./gradlew --status` confirms zero running Gradle daemons.
  - Zero active background tasks (`manage_task`) or subagents (`manage_subagents`).
  - Zero `.workflow/` scratch directories remain inside `/home/dastoor/Projects/MyPhone`.
- **Local-Only Git-Ignored Assets & Required Keys (Do Not Commit, Present on Disk):**
  - `/home/dastoor/Projects/MyPhone/local.properties`: requires `sdk.dir` pointing to the local Android SDK root.
  - `/home/dastoor/Projects/MyPhone/keystore/myphone-private.jks`: private release signing JKS (alias `myphone`; read via Gradle `releasePrivate` config and `scripts/publish-release.sh` with optional env overrides `MYPHONE_KEYSTORE`, `MYPHONE_KEY_ALIAS`, `MYPHONE_KEYSTORE_PASS`, `MYPHONE_KEY_PASS`).
  - `/home/dastoor/Projects/MyPhone/dist/`: local signed APK outputs (`MyPhone-v1.0.0.apk` through `MyPhone-v1.5.0.apk` and `.idsig` files).
- **Session Artifacts Preserved in Repository (`.syncpoint/`):**
  - `.syncpoint/runtime-snapshot.txt`: sanitized Linux runtime, git, socket, and user-systemd snapshot after stopping Gradle.
  - `.syncpoint/artifacts/learning_proposal.md`: accepted project automation proposal.
  - `.syncpoint/artifacts/orchestrate.py`, `orchestrate_white_incall.py`, `orchestrate_app_label.py`, `orchestrate_v150_features.py`, `resume_v150_phase4_loop.py`: `run_workflow` scripts executed during this session.

---

## 4. Decisions, Constraints & Dead Ends

- **Android GPU Force-Dark Protection:** Light Compose colors alone failed on physical hardware (Android RenderThread Force-Dark inverted `#F8FAFD` to `#101926` dark navy in `v1.4.0`). Fixed permanently in `v1.4.1` by combining `android:forceDarkAllowed="false"` on both `Theme.Phone` and `Theme.Phone.InCall`, `window.decorView.isForceDarkAllowed = false`, `LocalView.current.isForceDarkAllowed = false`, `ColorDrawable(WHITE)`, and pinning `InCallActivity` to `ThemeMode.LIGHT` (`dynamicColor = false`). Do not remove any of these layers.
- **Material 3 `AlertDialog` + `OutlinedTextField` Width in Robolectric Compose Tests:** Standard platform-width `AlertDialog` constraints wrapping `OutlinedTextField` triggered `AppNotIdleException` in `NewFeaturesUiTest`, and nested badge `testTag` modifiers inside clickable parents needed `semantics(mergeDescendants = true) {}` for deterministic UI lookup. Resolved by applying `DialogProperties(usePlatformDefaultWidth = false)` and `fillMaxWidth().padding(horizontal = 24.dp)` on input dialogs.
- **Compact `360x640` & Pixel Margin Preservation:** `InCallScreen` keeps `horizontal = 24.dp` outer margins and compact row sizing so `InCallScreenPixelRenderTest` margin pixel checks stay exact `#FFFFFF` and `NonPixelCompatibilityUiTest` buttons fit without scrolling.
- **Continuous OS Ringing (`IN_CALL_SERVICE_RINGING=false`):** Never re-enable in-app `RingtoneManager` playback or sound-enabled call notification channels; delegating ringing to system Telecom avoids single-ring cutoffs across OEMs.
- **Non-Destructive SQLite Upgrades (`DATABASE_VERSION = 2`):** `AppDatabaseHelper.onUpgrade` preserves existing v1 user data (`block_rules`, `blocked_call_logs`, `local_contacts`, `local_call_logs`, `local_voicemails`) using idempotent `CREATE TABLE IF NOT EXISTS` statements for `ivr_shortcuts`, `call_notes`, `speed_dials`, and `preferred_sim_accounts`.
- **Strict Offline Isolation:** `AndroidManifest.xml` declares zero `INTERNET` permission; QR code generation (`QrCodeGenerator.kt`) and caller ID announcement (`CallerIdAnnouncer.kt` with `TextToSpeech` + `en-IN` / fallback locale) work 100% offline. Because Indian carriers (`Jio`, `Airtel`, `Vi`, `BSNL`) rarely populate OS `VoicemailContract` audio streams, `VoicemailScreen` falls back cleanly to simulated playback progress when no playable URI exists.
- **No Unresolved Questions:** All `v1.5.0` feature specifications and UX defaults (`allowRepeatCallerBreakthrough = false`, `BlockingScheduleMode.STRICTLY_ALL`, `CallerIdAnnouncerMode.NEVER`, `flipToSilenceEnabled = true`) are settled and verified.

---

## 5. Post-Boot Linux Restoration Checklist

No background daemons, Docker containers, virtual environments, or local servers need to remain running. After cold-booting Linux tomorrow, verify the workspace in order:

```bash
cd /home/dastoor/Projects/MyPhone
git status -sb
git log -n 3 --oneline --decorate
ls -la local.properties keystore/myphone-private.jks dist/MyPhone-v1.5.0.apk
./gradlew testDebugUnitTest
```

If installing or testing `v1.5.0` directly on your Android phone over USB/wireless ADB:

```bash
adb devices
adb install -r dist/MyPhone-v1.5.0.apk
```

---

## 6. Ordered Next Steps

1. **Sync `SPEC.md` with `v1.5.0`:** Run `/update-spec` inside `/home/dastoor/Projects/MyPhone`, review the plain-English conceptual diff between `97fa55e` (`v1.4.2`) and current `main` (`v1.5.0`), and confirm `yes` to commit and push the updated `SPEC.md`.
2. **Real-Device Verification of `MyPhone-v1.5.0.apk`:** Install `dist/MyPhone-v1.5.0.apk` on your Android phone and verify:
   - Launcher icon displays `MyPhone` and call screens stay pure white `#FFFFFF` in both light and dark system themes.
   - Smart Series Blocker (`Recents` -> `Block / Pattern`) on `+91`, `0`-STD, or `140*` numbers shows live matching counts and contact warnings.
   - Repeat-Caller Breakthrough toggle and Blocking Schedule selector (`Strictly All` default vs `Night hours` / `Work hours` / `Custom`) work as expected in Settings and Blocked Numbers.
   - Saved IVR Action Pills, In-Call `Note` scratchpad + Recents search, Flip-to-Silence face-down trigger, offline Caller ID Announcer (`Headset only` / `Always`), Speed-Dial `2`–`9` long-press, `VCARD 3.0` `"Share QR"` scan, and Dual-SIM badge + per-contact preferred SIM work cleanly on live calls.
3. **Iterate on Any Physical-Device Polish:** If device testing reveals tweaks or new enhancements, use `/run-workflow-prompt-writer` followed by `/run-workflow` so `AGENTS.md` automatically verifies, bumps, and publishes the next release.
