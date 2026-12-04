/run-workflow
Orchestrate the feature below by writing a Python `run_workflow` script (e.g., in `.workflow/orchestrate.py` or the conversation scratch directory) and calling `run_workflow(ScriptPath=..., Description=...)` immediately. Do NOT scan source directories, implement feature code, or run test suites directly in this parent turn.

### Target Feature Specification
Build out all 10 convenience & productivity features (`1` through `10`) without breaking any existing functionality.

#### Detailed Self-Contained Specification & Non-Regression Guardrails

**Global Privacy, Schema & Non-Regression Invariants (Mandatory Across All 10 Features):**
- **Zero `INTERNET` & Zero `QUERY_ALL_PACKAGES` Permissions:** `app/src/main/AndroidManifest.xml` MUST NOT declare `android.permission.INTERNET` or `android.permission.QUERY_ALL_PACKAGES`, and MUST NOT add external cloud/network dependencies. Every feature operates 100% offline.
- **Zero Emoji Characters in UI:** Do NOT use emoji characters anywhere in `strings.xml` or Compose UI text/icons (`UiUxDesignExcellenceTest` strictly enforces vector-only `Icons.Rounded.*` / `Icons.AutoMirrored.Rounded.*` iconography).
- **Zero Regression Across All 259 Existing Tests (34 Suites):**
  - Append safe default parameter values to ALL modified data classes (`Contact`, `AppSettings`, `BlockingSettings`, `IncomingCallContext`, `CallContextSummary`, `PostCallFollowUp`, `MyPhoneVaultPayload`) and ALL modified `@Composable` functions.
  - Non-destructively upgrade `AppDatabaseHelper` using `CREATE TABLE IF NOT EXISTS` and idempotent `ensureColumnExists` (inspect `FeatureRepositoriesUpgradeTest.kt` and `CallLogCompletionAndSpamUpgradeTest.kt` first to preserve any DB version assertions).
  - Preserve 100% of `ROLE_DIALER` and `ROLE_CALL_SCREENING` manifest eligibility, all existing `Modifier.testTag`s, pure `#FFFFFF` `InCallScreen` background & outer `24.dp` margins (`isForceDarkAllowed == false`), `360x640` compact fit on `DialpadSheet` & `InCallScreen`, `BlockedNumbersScreen` Tab 0 rule viewport visibility, `MainPhoneScreen` default tab `"Contacts"` node count, and finite Compose animations (never `rememberInfiniteTransition` on idle screens).

---

#### 1. Dedicated Contact UPI ID Field + Offline "Receive Money" UPI QR Sheet
- **Saved Contact UPI ID (`ContactUpiRepository`):**
  - Persist optional per-number/per-contact UPI VPAs (e.g., `name@okicici`) in `AppDatabaseHelper` (`contact_upi_ids` table) and include them in `VaultBackupRepository` JSON export/import (with empty default for backward compatibility).
  - Add an optional **UPI ID** input field in `CreateEditContactDialog` (`testTag = "contact_dialog_upi_id_field"`) and display/edit support in `ContactDetailSheet` (`testTag = "contact_detail_upi_id_row"`).
  - Wire saved Contact UPI ID as the highest-priority `pa=` source in `PaymentLaunchHelper` (ahead of free-form note VPA hints and `<10digits>@mapper.npci`).
- **Offline "Receive Payment QR" Sheet (`ReceiveUpiQrDialog`):**
  - Add `personalUpiId: String = ""` and `personalUpiName: String = ""` to `AppSettings` (`SettingsRepository` + `VaultBackupRepository`), configurable in `SettingsScreen` (`testTag = "settings_personal_upi_row"`).
  - Surface a **Receive UPI QR** dialog (`testTag = "receive_upi_qr_dialog"`, triggerable from `MainPhoneScreen` overflow menu `testTag = "overflow_receive_upi_qr"` and `SettingsScreen` `testTag = "settings_receive_upi_qr_button"`) with optional amount (`am=`) and note (`tn=`) inputs that renders a crisp offline QR code via `QrCodeGenerator` encoding `upi://pay?pa=<personalUpiId>&pn=<personalUpiName>&am=<optional>&cu=INR`.

#### 2. "Call with Context / Pre-Call Heads-Up" (`PreCallContextHelper` & `PreCallContextDialog`)
- Implement `PreCallContextHelper` formatting concise pre-call heads-up messages (`"Calling now: Urgent"`, `"Calling now: Quick question"`, `"Calling now: At the gate"`, or custom text) and dispatching via SMS (`smsto:` with `sms_body`) or WhatsApp (`DirectChatHelper.buildWhatsAppMessageUri`) paired with initiating the call (`onPlaceCall`).
- Expose **"Call with Context"** in `ContactDetailSheet` (`testTag = "contact_action_call_with_context"`) and `RecentsScreen` expanded actions (`testTag = "recent_action_call_with_context"`), opening `PreCallContextDialog` (`testTag = "pre_call_context_dialog"`) with preset chips (`testTag = "pre_call_preset_urgent"`, `testTag = "pre_call_preset_quick"`, `testTag = "pre_call_preset_gate"`), channel selector (SMS vs WhatsApp), and **"Send & Call"** button (`testTag = "pre_call_send_and_dial_button"`).

#### 3. Opt-In Hands-Free Earbud/Car Auto-Answer & "Raise to Ear" Audio Switch
- **Bluetooth / Wired Headset Auto-Answer (`HeadsetAutoAnswerController`):**
  - Add `HeadsetAutoAnswerMode` (`OFF` [default], `FAVORITES_AND_VIP`, `CONTACTS_ONLY`, `ALL_NON_SPAM`) and `headsetAutoAnswerDelaySeconds: Int = 5` (`3`, `5`, `10`s) to `AppSettings` (`SettingsScreen` `testTag = "settings_headset_auto_answer_row"`).
  - Implement unit-testable `HeadsetAutoAnswerController` integrated into `PhoneInCallService`: activates ONLY during incoming `STATE_RINGING` when active audio route is `BLUETOOTH` or `WIRED_HEADSET`, caller is NOT flagged as spam (`!primaryCall.isSpam`), and caller satisfies the selected mode; waits `delaySeconds` (so `CallerIdAnnouncer` announces the caller first) before calling `call.answer(VideoProfile.STATE_AUDIO_ONLY)`, cancelling immediately if route disconnects, ringer is silenced, or call state changes.
- **Raise-to-Ear Speaker→Earpiece Switch (`RaiseToEarDetector`):**
  - Add `raiseToEarSwitchEnabled: Boolean = false` in `AppSettings` (`SettingsScreen` `testTag = "settings_raise_to_ear_switch"`).
  - Implement testable `RaiseToEarDetector` (`Sensor.TYPE_PROXIMITY` + `Sensor.TYPE_ACCELEROMETER`, zero new permissions) in `PhoneInCallService` that switches active call audio from `SPEAKER` to `EARPIECE` when the phone is lifted upright (`y > 6.5f`) AND proximity becomes near, unregistering cleanly on call end/destroy.

#### 4. VIP Priority Contacts & Custom Relationship Tags (`VIP`, `Family`, `Work`, `Doctor`, `Delivery`)
- Implement `ContactTagsRepository` (`contact_tags` table in `AppDatabaseHelper`, synced in `VaultBackupRepository`) supporting predefined + custom tags (`VIP`, `Family`, `Work`, `Doctor`, `Delivery`).
- Add tag assignment chips in `ContactDetailSheet` (`testTag = "contact_tags_section"`, `testTag = "contact_tag_chip_VIP"`, etc.) and tag filtering in `ContactsScreen` (`testTag = "contacts_tag_filter_row"`, rendered cleanly without altering default `MainPhoneScreen` tab `"Contacts"` text count!).
- **First-Ring VIP Breakthrough:** Add `isVipContact: Boolean = false` to `IncomingCallContext` in `CallBlockingEvaluator` and populate it in `BlockedNumbersRepository`. Contacts tagged `VIP` bypass `Strict Focus Shield` (`SpamShieldTileService`), blocking schedule windows, unknown/wildcard blocks, and heuristic spam filters on the **first** ring!

#### 5. Birthday & Anniversary Nudge on Call Context Card & Favorites
- Implement pure `ContactOccasionEvaluator` (with injectable `today: LocalDate = LocalDate.now()`) parsing `YYYY-MM-DD` and `--MM-DD` dates from `ContactsContract.CommonDataKinds.Event` (`TYPE_BIRTHDAY`, `TYPE_ANNIVERSARY`) loaded in `ContactsRepository` (plus optional `birthday: String? = null` on `Contact`).
- When a caller/contact has a birthday or anniversary today or within the next 2 days (`0..2` days), populate `occasionLabel: String? = null` on `CallContextSummary` (`InCallScreen` `testTag = "incall_occasion_badge"`, rendered ONLY when non-null!) and display a compact badge on `FavoritesScreen` (`testTag = "favorite_occasion_badge_*"`).

#### 6. Offline Contact Hygiene: Duplicate Merger & E.164 Number Formatter
- Implement pure, unit-testable `ContactHygieneAnalyzer` identifying:
  1. **Duplicate Contacts:** Contacts sharing the same normalized phone key (`PhoneNumberNormalizer.normalizeLookupKey`) or identical case-insensitive trimmed display name.
  2. **Unformatted Local Numbers:** Saved numbers missing an explicit `+` E.164 country prefix that can be cleanly normalized using `defaultCountryIso`.
- Expose a preview-first **Contact Cleanup** dialog/sheet (`ContactCleanupDialog`, `testTag = "contact_cleanup_dialog"`, reachable from `SettingsScreen` `testTag = "settings_contact_cleanup_button"`) listing duplicate groups and unformatted numbers with explicit user-confirmed **Merge Duplicates** (`testTag = "contact_cleanup_merge_button"`) and **Normalize to E.164** (`testTag = "contact_cleanup_format_e164_button"`) actions.

#### 7. Smart Rule-Based Dual-SIM Routing (`SimRoutingEvaluator`)
- Define `@Serializable data class SimRoutingRule` (matching by `contactTag`, `dialPrefix`, or `workHoursOnly` Mon–Fri 09:00–18:00 -> target `simSlotIndex` / `accountId`, enabled flag) stored in `SettingsRepository` (`AppSettings.simRoutingRules`, included in `VaultBackupRepository`, empty by default).
- Implement pure `SimRoutingEvaluator` consulted by `DialerCallController` / `MainViewModel` when no explicit per-contact preferred SIM overrides it, and expose a **Smart SIM Routing Rules** manager dialog (`SimRoutingRulesDialog`, `testTag = "sim_routing_rules_dialog"`) from `SettingsScreen` (`testTag = "settings_sim_routing_rules_row"`).

#### 8. Post-Call Quick Voice Memo (`VoiceNotesRepository` & `VoiceNoteRecorderController`)
- Declare `<uses-permission android:name="android.permission.RECORD_AUDIO" />` in `AndroidManifest.xml` (normal/runtime permission requested ONLY when tapping Record Voice Memo — never on app startup!).
- Implement `VoiceNotesRepository` (`voice_call_notes` table in `AppDatabaseHelper` storing `id`, `normalized_number`, `file_path`, `duration_seconds`, `created_at_millis`) storing audio files under `context.filesDir/voice_notes/`, paired with an injectable/mockable `VoiceNoteRecorderController` wrapping `MediaRecorder` and `MediaPlayer` safely in `runCatching` (auto-capping memos at 60s).
- Surface **Voice Memo** record/play controls on `post_call_followup_card` (`testTag = "followup_action_voice_note"`) and inside `ContactDetailSheet` (`testTag = "contact_voice_notes_section"`).

#### 9. Focus Shield Missed-Call Auto-Reply / Quick Reply (Saved Contacts Only)
- Add `focusShieldAutoReplyEnabled: Boolean = false` and `focusShieldAutoReplyMessage: String = "In Focus Mode right now - please message me if urgent."` to `AppSettings` (`SettingsScreen` `testTag = "settings_focus_auto_reply_switch"`, synced in `VaultBackupRepository`).
- Implement `FocusShieldReplyHelper`: when `Strict Focus Shield` blocks/silences an incoming call from a **saved contact** (`isSavedContact == true`, NEVER unknown/spam numbers!), post a helpful notification / record a pending Focus reply action (and when `focusShieldAutoReplyEnabled && SEND_SMS/smsto` handler is invoked or test hook runs, build/dispatch the reply safely via `runCatching`).

#### 10. Pinned "Quick Helpline & IVR Tree" Hub + Active Talk vs. On-Hold Time Tracker
- **Quick Helpline & IVR Hub (`HelplineIvrDialog`):** Group contacts/numbers that have saved `IvrShortcutsRepository` shortcuts (plus user-addable helpline entries) into a 1-tap **IVR & Helplines** quick sheet (`testTag = "ivr_helplines_dialog"`, reachable from `MainPhoneScreen` overflow menu `testTag = "overflow_ivr_helplines"` and `DialpadSheet`) so users can dial customer care with pre-attached DTMF steps in one tap.
- **Active Talk vs. On-Hold Duration Tracker:** In `CallManager`, track cumulative time spent in `Call.STATE_HOLDING` (`holdDurationSeconds`) alongside connected talk duration (`durationSeconds`), passing `holdDurationSeconds: Long = 0L` onto `PostCallFollowUp` and rendering a compact `"Hold <mm:ss>"` badge (`testTag = "followup_hold_duration_badge"`) on `post_call_followup_card` whenever `holdDurationSeconds > 0L`.

### Detected Root Build & Test Commands
- Fast syntax/typecheck/build command: `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin`
- Unit, integration & Robolectric Compose UI test command: `./gradlew :app:testDebugUnitTest`
- Release APK & lint verification command: `./gradlew :app:assembleDebug`

### Model Routing & Token-Efficiency Rules
1. `run_workflow` `agent()` contract: call `await agent(prompt=..., schema=RESULT_SCHEMA, role=..., type_name="self", workspace="inherit", model=...)` as a fresh single-use agent on every phase so every subagent starts in a clean context. Always pass a valid JSON `schema` (e.g., `{"type": "object", "properties": {"status": {"type": "string"}, "summary": {"type": "string"}}, "required": ["status", "summary"]}`) and instruct every child agent to call `finish` with matching JSON when done.
2. Tier mapping (`agent(model=...)` accepts `"inherit"`, `"pro"`, `"flash"`, `"flash_lite"`):
   - `MODEL_HIGH` (`gemini-4-carbon-high` -> `"inherit"` if the active session runs `gemini-4-carbon-high`, else `"pro"`): Used ONLY for (a) Phase 1 scoped planning on relevant files, (b) Phase 3 spec-anchored unit/functional/edge-case/integration/UI-e2e test writing, (c) Phase 5 failure triage when tests fail, and (d) at most ONE stall-escalation fix pass. Never call `MODEL_HIGH` when tests pass.
   - `MODEL_CODER` (`gemini-4-hydrogen-medium` -> `"flash"`): Used for Phase 2 initial implementation and Phase 6 targeted repair deltas; must run the fast syntax/typecheck/build command before calling `finish`.
   - Test Runner (`Python subprocess` + `MODEL_LOW` / `gemini-4-hydrogen-low` -> `"flash_lite"`): Use 0-token Python `subprocess.run(...)` in the coordinator script to clear `.workflow/failures/`, run all CLI test suites, count failures, and write raw stack traces verbatim into `.workflow/failures/`. Spawn a fresh `model="flash_lite"` agent ONLY if a dev server or live `/browser` verification is required beyond CLI tests.
3. State handoff on disk only: pass state strictly through `.workflow/change-code-plan.md`, `.workflow/locked-tests.json`, and `.workflow/failures/` (never paste large code or full logs into prompts).

### One-Time Setup (Phases 1–3, Run Once)
- `phase("Phase 1: Scoped Architecture Plan")` (`MODEL_HIGH`):
  Inspect ONLY files directly relevant to the Target Feature Specification (including any `@file` references). Create `.workflow/change-code-plan.md` containing:
  1. Scoped architecture plan and minimal file change list.
  2. Exact file paths, module exports, and function/type/API signatures.
  3. Exact UI `data-testid` / Compose `testTag` selectors (whenever UI changes apply).
  4. Verified fast syntax/typecheck/build command and exact unit/integration/e2e test commands.
  5. Itemized `- [ ]` acceptance checklist mapped 1:1 to every spec requirement (Features 1–10 + global privacy & non-regression invariants).
- `phase("Phase 2: Initial Implementation")` (`MODEL_CODER`):
  Start in a clean context, read `.workflow/change-code-plan.md`, implement the planned code and `testTag` selectors, mark implemented checklist items `[x]`, and run the fast syntax/typecheck/build command (fixing any build/type errors) before calling `finish`.
- `phase("Phase 3: Spec-Anchored Test Suite")` (`MODEL_HIGH`):
  Start in a clean context, read the Target Feature Specification and `.workflow/change-code-plan.md` contracts, and write high-coverage unit, functional, edge-case, integration, and Robolectric Compose UI tests anchored STRICTLY to the feature spec rather than copying Phase 2 implementation bugs. Include stress/load tests ONLY if explicit load/throughput/latency targets appear in the Target Feature Specification. Write every new test file path to `.workflow/locked-tests.json` (`{"locked_tests": [...]}`). Have the Python coordinator snapshot `.workflow/locked-tests.json` file contents/hashes and capture an initial non-destructive git checkpoint (excluding `.workflow/` and `crq-*.md`).

### Bounded Repair Loop (Phases 4–6, Loop ONLY on Failure)
- `phase(f"Phase 4: Test Execution #{attempt}")` (0-token Python `subprocess` + optional `MODEL_LOW`):
  1. Clear `.workflow/failures/` (`shutil.rmtree` + `mkdir`).
  2. Run fast build/typecheck and all configured CLI test suites via Python `subprocess.run(..., capture_output=True, text=True)` without modifying any test files; write raw failing stdout/stderr and verbatim stack traces to `.workflow/failures/<suite>.log` and compute `failing_test_count`.
  3. Only if live dev-server or interactive `/browser` checks are required by the plan and not covered by CLI e2e tests, run a single clean-context `agent(..., model="flash_lite")` to execute the check and write any failure trace verbatim into `.workflow/failures/browser.log` without editing project files.
  4. IMMEDIATE GREEN EXIT: If zero tests fail (`failing_test_count == 0` and `.workflow/failures/` has no failures) and all checklist items in `.workflow/change-code-plan.md` pass, log completion and EXIT THE WORKFLOW IMMEDIATELY (never invoke `MODEL_HIGH` when green).
- `phase(f"Phase 5: Failure Triage #{attempt}")` (`MODEL_HIGH`):
  Start in a clean context, read `.workflow/failures/*`, `.workflow/change-code-plan.md`, the Target Feature Specification, and only the implicated source/test lines. Mark passing checklist items `[x]` and write/replace a concise `## Pending Fixes` delta in `.workflow/change-code-plan.md`. Do NOT edit locked tests unless 100% certain an assertion contradicts the Target Feature Specification (if legitimately corrected, refresh the coordinator's locked-test snapshot before Phase 6).
- `phase(f"Phase 6: Targeted Fix #{attempt}")` (`MODEL_CODER`):
  Start in a clean context and implement ONLY `## Pending Fixes` from `.workflow/change-code-plan.md` without touching any path in `.workflow/locked-tests.json`. Immediately after Phase 6 returns, the Python coordinator MUST check `git diff` / hashes for every file in `.workflow/locked-tests.json` against the post-Phase-5 snapshot and auto-revert unauthorized test edits, verify the fast syntax/typecheck/build command succeeds, and loop back to Phase 4.

### Anti-Infinite-Loop Circuit Breaker (Enforce in Python Coordinator)
1. Retry cap: Limit the repair loop to 4 retries by default, extending up to at most 8 retries ONLY while `failing_test_count` strictly decreases (`failing_test_count < best_failures`).
2. Best-checkpoint rollback: Update `best_checkpoint` (non-destructive git tree/stash snapshot excluding `.workflow/` and `crq-*.md`) whenever `failing_test_count < best_failures`. If a fix increases failures (`failing_test_count > best_failures`), immediately revert workspace files (excluding `.workflow/` and `crq-*.md`) to `best_checkpoint`.
3. Single stall escalation: Track consecutive `MODEL_CODER` passes stalled on the same `failing_test_count`. If `MODEL_CODER` stalls twice on the same failure count, run AT MOST ONE `MODEL_HIGH` direct-code-fix escalation pass (still enforcing `.workflow/locked-tests.json` protection and fast build/typecheck), then re-run Phase 4.
4. Blocked report & clean stop: If failures persist once the retry budget is exhausted or after the single `MODEL_HIGH` escalation pass fails to resolve/reduce them, restore `best_checkpoint` if healthier, write `.workflow/blocked-report.md` (summary of remaining failures, verbatim stack trace excerpts, fixes tried, and recommended manual resolution), and stop immediately.
