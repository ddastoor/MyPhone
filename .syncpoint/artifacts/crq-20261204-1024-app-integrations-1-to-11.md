/run-workflow
Orchestrate the feature below by writing a Python `run_workflow` script (e.g., in `.workflow/orchestrate.py` or the conversation scratch directory) and calling `run_workflow(ScriptPath=..., Description=...)` immediately. Do NOT scan source directories, implement feature code, or run test suites directly in this parent turn.

### Target Feature Specification
build out all apps 1 - 11 that you suggested above.
Make sure you don't break existing functionality at all, though.

#### Detailed Self-Contained Breakdown of All 11 Integrations & Non-Regression Guardrails

**Global Privacy & Non-Regression Invariants (Mandatory Across All 11 Items):**
- **Zero `INTERNET` Permission:** `app/src/main/AndroidManifest.xml` MUST NOT declare `android.permission.INTERNET`. Every integration below operates 100% locally via Android `ContentProvider`s (`CalendarContract`, `ContactsContract`), Storage Access Framework (SAF), `FileProvider`, App `Intent`s, `ACTION_PROCESS_TEXT`, `TileService`, `AppWidgetProvider`, and `ShortcutManager`.
- **Graceful External-App Fallbacks:** Every external `Intent` (`startActivity` / `PendingIntent`) MUST handle missing target apps gracefully (`runCatching` + fallback chooser or user-visible Toast/Snackbar feedback — never throwing unhandled `ActivityNotFoundException` on minimal ROMs or Robolectric).
- **Zero Regression to Existing Functionality:** Preserve 100% of existing `ROLE_DIALER` and `ROLE_CALL_SCREENING` manifest eligibility, existing `MainPhoneScreen` navigation/tabs (`Favorites`, `Recents` with `All`/`Missed`/`Non-spam`/`Spam`, `Contacts`, `Voicemail`), `InCallScreen` call controls, `PhoneCallScreeningService`, `SpamProtectionEngine`, `BlockedNumbersRepository`, `VaultBackupRepository` (include any new settings fields with safe defaults for backward-compatible JSON restore), and all existing Compose `testTag` contracts and 189+ existing tests.

**Part 1: Google Workspace & Google Apps Integrations (Items 1–5)**

1. **Google Calendar — Two-Way Context, Busy-Aware Smart Decline & Conference Bridge Auto-Dialer:**
   - Declare optional `<uses-permission android:name="android.permission.READ_CALENDAR" />` in `AndroidManifest.xml`. Degrade cleanly with zero crashes when `READ_CALENDAR` is not granted (request permission only on opt-in or Settings/Calendar card action, never blocking core dialing/answering).
   - **Live Meeting Context on Incoming & Ongoing Calls:** Query `CalendarContract.Instances` (and `CalendarContract.Attendees` when available) for today's events. When an incoming/active caller's name, number, or contact email matches an event title/attendee, display a meeting context chip on the Call Context Card (`testTag = "incall_calendar_context_chip"`), e.g., `"Today 3:00 PM • <Event Title>"`.
   - **Busy-Aware Smart Decline SMS:** When a call rings while the user is inside an active busy `CalendarContract` event (`AVAILABILITY_BUSY`, `begin <= now < end`), dynamically prepend a contextual quick-decline SMS option (`"In a meeting until <formatted end time> — I'll call you right back."`) at the top of the incoming-call Decline-with-SMS sheet while keeping all existing user quick responses intact.
   - **1-Tap Conference Bridge + DTMF PIN Auto-Joiner:** Implement a pure, unit-testable `ConferenceBridgeParser` that extracts dial-in phone numbers and meeting PINs/passcodes from upcoming Calendar event locations/descriptions (`Google Meet`, `Zoom`, `Teams`, `Webex`, generic `PIN:` / `Passcode:` patterns) into a `tel:<number>,<pin>#` dial string. Surface a compact, dismissible **"Next Meeting Dial-In"** card (`testTag = "next_meeting_dialin_card"`) on Favorites/Dialpad when an upcoming meeting within the next 60 minutes has a dial-in bridge.
   - Keep existing `CallbackReminderDialog` `CalendarContract.Events.CONTENT_URI` `ACTION_INSERT` functionality working unchanged.

2. **Google Meet — Voice-to-Video Escalation & Contact Video Action:**
   - Implement a `VideoCallIntegrationHelper` that inspects `ContactsContract.Data` for Google Meet (`com.google.android.apps.tachyon` MIME types) and builds safe Google Meet / system video-call intents (`com.google.android.apps.tachyon` targeted `ACTION_VIEW` / `tel:` or fallback carrier video / Play-safe Toast feedback if unavailable).
   - Add a **Video Call (Meet)** action button (`testTag = "contact_action_meet_video"`) in Contact Detail sheets & Recents item actions, and add a **"Meet / Video"** action (`testTag = "incall_action_meet_video"`) inside `InCallScreen` so users can escalate an active voice call to Google Meet in one tap.

3. **Google Tasks & Google Keep — Post-Call Action Items:**
   - Track the most recently completed call session in `CallManager` / `MainViewModel` so `MainPhoneScreen` surfaces a lightweight, dismissible **Post-Call Follow-Up Banner/Sheet** (`testTag = "post_call_followup_card"`, also triggerable from Contact Detail / Call Notes) with 1-tap actions:
     - **"Add to Tasks"** (`testTag = "followup_action_google_tasks"`): Builds an `Intent.ACTION_SEND` (`text/plain`) pre-filled with `Follow up with <Name or Number>` + latest Call Note, targeting Google Tasks (`com.google.android.apps.tasks`) when installed and falling back cleanly to `Intent.createChooser(...)`.
     - **"Save to Keep"** (`testTag = "followup_action_google_keep"`): Targets Google Keep (`com.google.android.apps.keep`) with `Intent.ACTION_SEND` (`EXTRA_SUBJECT` + `EXTRA_TEXT`) and falls back cleanly to `Intent.createChooser(...)`.

4. **Google Docs — Instant "Contact Call Dossier" & Meeting Brief Export:**
   - Implement a pure formatter (`CallDossierFormatter`) that compiles a Contact's details (name, numbers, email, address), chronological call history (date, direction, duration, SIM), and all timestamped `CallNotesRepository` notes into clean Markdown and HTML/plain-text brief formats.
   - Configure a `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`, cache export directory) in `AndroidManifest.xml` + `res/xml/file_paths.xml`.
   - In Contact Detail sheet (and Call Notes view), add **"Export Brief to Docs"** (`testTag = "contact_action_export_docs"`) supporting opening/sharing the generated dossier to Google Docs (`com.google.android.apps.docs.editors.docs` with `FLAG_GRANT_READ_URI_PERMISSION` + chooser fallback) as well as saving via SAF (`ACTION_CREATE_DOCUMENT`, `.md`) into any Google Drive folder.

5. **Google Sheets — Work / Client Call Billing & Expense `.csv` Exporter:**
   - Implement `CallLogCsvExporter` producing RFC-4180-compliant UTF-8 CSV with columns: `Date,Time,Name,Number,Direction,DurationSeconds,BillableMinutes,SimSlot,SpamVerdict,CallNote` (`BillableMinutes = ceil(durationSeconds / 60.0).toInt()` for connected calls, `0` otherwise), with filtering by **Date Range (All / Last 7d / Last 30d), Direction, Search/Contact query, and SIM label**.
   - Expose **"Export Call Log (Sheets / CSV)"** (`testTag = "export_call_log_sheets_button"`) in `CallInsightsScreen` and `SettingsScreen` (Data / Backup section), allowing both **Open in Google Sheets** (`com.google.android.apps.docs.editors.sheets` via `FileProvider` `text/csv` URI with chooser fallback) and **Save CSV to Drive / Files** (`ACTION_CREATE_DOCUMENT`).

**Part 2: Other Default Phone Apps & Deep Android OS Surfaces (Items 6–11)**

6. **Any Browser / Email / PDF App — Floating Text Selection `"Dial / Chat"` (`ACTION_PROCESS_TEXT`):**
   - Register an exported activity or `<activity-alias>` (e.g., `.ProcessTextDialActivity`) in `AndroidManifest.xml` handling `android.intent.action.PROCESS_TEXT` with `<category android:name="android.intent.category.DEFAULT" />` and `<data android:mimeType="text/plain" />` (`android:label="Dial / Chat"`).
   - Parse `Intent.EXTRA_PROCESS_TEXT` through `SmartDialClipParser`, route valid extracted numbers (+ DTMF extensions) directly into `MainActivity`'s Dialpad pre-filled with a quick Direct Chat trigger, and show a friendly Toast without crashing when selected text contains no dialable digits.

7. **Default Maps App — Address Chip & 1-Tap `geo:` Navigation:**
   - Extend `Contact` model (default `postalAddress: String? = null` so all existing `Contact(...)` call sites remain source-compatible!) and `ContactsRepository` to load `ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS` when `READ_CONTACTS` is granted.
   - Show an **Address & Navigate** row/chip (`testTag = "contact_action_navigate_maps"` in Contact Detail and `testTag = "incall_address_navigate_chip"` on the Call Context Card when present) that launches `Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(address)}"))` safely.

8. **Default Email App — 1-Tap `"Send Call Follow-Up Email"` (`mailto:`):**
   - When a Contact has a non-blank `email`, show a **"Follow-Up Email"** action (`testTag = "contact_action_followup_email"`) in Contact Detail and on the Post-Call Follow-Up card (`testTag = "followup_action_email"`), building an `Intent.ACTION_SENDTO` `mailto:` URI pre-populated with subject `"Follow-up from our call (<YYYY-MM-DD>)"` and body pre-filled with the latest Call Note (if any).

9. **Default Clock App — In-Call Timebox Timer (`AlarmClock.ACTION_SET_TIMER`):**
   - Declare `<uses-permission android:name="com.android.alarm.permission.SET_ALARM" />` in `AndroidManifest.xml`.
   - Add an **In-Call Timer** control (`testTag = "incall_action_set_timer"`) in `InCallScreen` opening a compact preset picker (`5 min`, `10 min`, `15 min`, `30 min`) that dispatches `AlarmClock.ACTION_SET_TIMER` with `AlarmClock.EXTRA_LENGTH` (seconds), `AlarmClock.EXTRA_MESSAGE` (`"Call timebox: <Caller>"`), and `AlarmClock.EXTRA_SKIP_UI = true` (falling back safely with a Toast if no Clock app handles it).

10. **Default Payment / UPI Apps — Post-Call & Contact `"Pay Number"` Shortcut:**
    - Add a `PaymentLaunchHelper` (alongside `DirectChatHelper`) that extracts the clean local/10-digit subscriber number (or E.164 digits), copies it to `ClipboardManager` with confirmation, and launches an installed UPI / payment app chooser (`upi://pay` `ACTION_VIEW` query check with safe clipboard-only fallback if no UPI app is installed).
    - Expose **"Pay Number"** (`testTag = "action_pay_number"`) in the Direct Chat / Contact / Post-Call Follow-Up actions.

11. **Default Launcher & System Shade — Quick Settings Shield Tile, Home Screen Widgets & Dynamic Shortcuts:**
    - **Quick Settings "Spam Shield" Tile (`SpamShieldTileService` extends `TileService`):** Register exported service with `android.permission.BIND_QUICK_SETTINGS_TILE` in `AndroidManifest.xml`. Toggling activates/deactivates **Strict Focus / Unknown Shield Mode** (`strictFocusShieldUntilMillis` / `strictFocusShieldEnabled` in `AppSettings`, auto-expiring after 60 minutes by default or manual toggle off), honored by `BlockedNumbersRepository` / `CallBlockingEvaluator` to silence or reject non-contacts & suspected spam while always allowing saved contacts, verified-safe numbers, repeat-caller breakthroughs (if enabled), and emergency numbers. Also show an active shield indicator/toggle in `SettingsScreen` / `BlockedNumbersScreen` (`testTag = "strict_focus_shield_toggle"`).
    - **Home Screen Widgets (`AppWidgetProvider`):** Register two lightweight, reliable `RemoteViews` `AppWidgetProvider`s in `AndroidManifest.xml` (`res/xml/` widget info + `res/layout/` RemoteViews layouts):
      1. `SpeedDialWidgetProvider`: Displays configured Speed-Dial / top Favorites entries for 1-tap dialing into `MainActivity` (`ACTION_DIAL`).
      2. `FollowUpWidgetProvider`: Displays upcoming Callback Reminders & due Stay-in-Touch contacts count/preview, tapping deep into MyPhone.
    - **Dynamic Launcher Shortcuts (`AppShortcutsPublisher`):** Use `ShortcutManager` / `ShortcutManagerCompat` to publish up to 4 dynamic shortcuts (Dialpad, Toggle Spam Shield, and top 2 Favorites/Speed-Dials) safely whenever app starts or Favorites/Speed-Dials change.

### Detected Root Build & Test Commands
- Fast syntax/typecheck/build command: `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin`
- Unit, integration & Robolectric Compose UI test command: `./gradlew :app:testDebugUnitTest`
- Release APK & lint verification command (post-test sanity check if needed; do NOT bump version or publish GitHub release inside the workflow unless explicitly instructed after workflow completion): `./gradlew :app:assembleDebug`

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
  5. Itemized `- [ ]` acceptance checklist mapped 1:1 to every spec requirement (Items 1 through 11 + non-regression & zero-INTERNET guardrails).
- `phase("Phase 2: Initial Implementation")` (`MODEL_CODER`):
  Start in a clean context, read `.workflow/change-code-plan.md`, implement the planned code and `testTag` selectors, mark implemented checklist items `[x]`, and run the fast syntax/typecheck/build command (fixing any build/type errors) before calling `finish`.
- `phase("Phase 3: Spec-Anchored Test Suite")` (`MODEL_HIGH`):
  Start in a clean context, read the Target Feature Specification and `.workflow/change-code-plan.md` contracts, and write high-coverage unit, functional, edge-case, integration, and Robolectric Compose UI tests anchored STRICTLY to the feature spec rather than copying Phase 2 implementation bugs. Include stress/load tests ONLY if explicit load/throughput/latency targets appear in the Target Feature Specification. Write every NEW test file path to `.workflow/locked-tests.json` (`{"locked_tests": [...]}`). Have the Python coordinator snapshot `.workflow/locked-tests.json` file contents/hashes and capture an initial non-destructive git checkpoint (excluding `.workflow/` and `crq-*.md`).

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
