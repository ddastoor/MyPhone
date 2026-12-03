/run-workflow
Orchestrate the feature below by writing a Python `run_workflow` script (e.g., in `.workflow/orchestrate.py` or the conversation scratch directory) and calling `run_workflow(ScriptPath=..., Description=...)` immediately. Do NOT scan source directories, implement feature code, or run test suites directly in this parent turn.

### Target Feature Specification
1) there might be a bug - a A fully completed call did not appear in the recents list. Please check and fix. I may have used the phone pop to either answer or disconnect the call (i don't remember now)

2) match and extend google phone apps' spam protection mechanism. Make it even more awesome !!!

3) Add spam and "non spam tabs too like google phone app

4) toggle in settings where blocked and spam don't show up in the "all" tab at all

5) in the speed dial card (see attachmeent), remove the list of contact suggestions completely, and let the user be able to select from his contacts.

Make sure you don't break existing functionality !!!

Reference Attachment:
- `/home/dastoor/.gemini/antigravity/brain/37466b5c-caa6-46eb-a35c-530f050b55ef/.user_uploaded/media_1796276691213_c47067f1.jpg` (shows the `"Speed dial 2"` modal dialog card over Settings -> `"Speed dial (2–9)"`, containing `Phone number` and `Label (optional)` outlined fields followed by an inline 4-row contact suggestion list `Advait India`, `Afaq Innova`, `Afaq Kashmir`, `Afraz` above `Cancel` / `Save`).

Resolved Requirements & Acceptance Criteria (100% Offline, Zero `INTERNET` Permission, India `+91` + Worldwide Compatibility & Zero Regression on Existing 119 Tests):
1. Requirement 1 — Fix Completed Calls Missing from Recents (Including Notification Popup Answer / Hangup):
   - Audit and fix the end-to-end call completion -> `CallLogRepository` -> `RecentsScreen` pipeline across `PhoneInCallService`, `CallManager`, `CallNotificationActionReceiver` (heads-up popup Answer / Decline / Hangup actions), `DialerCallController`, and `CallLogRepository`:
     - Handle Android Telecom's asynchronous delay in writing `CallLog.Calls` rows after `onCallRemoved` / `disconnectPrimaryCall` (especially when a call is answered and/or disconnected from the notification popup without `MainActivity` transitioning through `ON_RESUME`): trigger both immediate refresh and bounded delayed post-disconnect refresh(es) on `CallLogRepository`, and ensure `ContentObserver` on `CallLog.Calls.CONTENT_URI` is registered whenever `READ_CALL_LOG` permission is held.
     - Record/reconcile completed incoming, outgoing, missed, and rejected calls tracked by `CallManager` / `PhoneInCallService` so that even if OS `CallLog` provider write lags or `READ_CALL_LOG` is absent, the completed call (with accurate direction, duration, timestamp, and `simLabel`) is guaranteed to appear in `RecentsScreen` and is cleanly deduplicated against the system `CallLog.Calls` row once present (zero missing calls and zero duplicate rows).
2. Requirement 2 — Match & Extend Google Phone's Spam Protection Mechanism (100% On-Device):
   - Build a comprehensive offline `SpamProtectionEngine` and local `SpamReputationRepository` (persisted non-destructively in `AppDatabaseHelper` via `CREATE TABLE IF NOT EXISTS` / `ensureColumnExists` preserving all existing tables & rows):
     - Multi-signal spam assessment (`NONE`, `SUSPECTED_SPAM`, `HIGH_CONFIDENCE_SPAM`, `USER_REPORTED_SPAM`, `VERIFIED_SAFE`) combining:
       (a) Carrier STIR/SHAKEN `Connection.VERIFICATION_STATUS_FAILED` / attestation signals,
       (b) Regional & international telemarketer/robocall prefix intelligence (India `140*`, `1600*` commercial headers, spoofed/sequential/repeated-digit anomalies, international wangiri/high-risk prefixes) for unknown non-contact numbers,
       (c) Behavioral call-velocity heuristics from recent call history (e.g., ultra-short `< 3s` missed-call ping rings or rapid repeated unknown-series calls),
       (d) User-curated local Spam Reputation DB: one-tap **"Report spam"** (with category tags such as `Telemarketer`, `Scam / Fraud`, `Robocall`, `Loan / Promo`, `Phishing`, `Other`, plus optional auto-block) and one-tap **"Not spam" (Mark Verified Safe)** in `RecentsScreen` / `ContactDetailSheet` so safe numbers bypass spam heuristics permanently.
     - Extended Google Phone-style Spam Controls in `SettingsScreen` & `BlockedNumbersScreen`:
       - `Caller ID & spam` identification toggle, `Filter suspected spam calls` toggle, and an extended **Spam Protection Mode** selector (e.g., `WARN_ONLY`, `SILENCE_RINGER`, `AUTO_REJECT_SPAM`, plus optional stricter auto-screening for high-risk telemarketer prefixes like `140*`).
     - Clear Google Phone-style visual spam warnings (`"Suspected spam caller"` / `"Spam • <Category>"`) on `InCallScreen` (preserving pure `#FFFFFF` surface, `isForceDarkAllowed == false`, and high-contrast readable styling), `CallNotificationManager`, and `RecentsScreen`.
3. Requirement 3 — Add `"Spam"` and `"Non-spam"` Filter Tabs in Recents (Like Google Phone):
   - Extend `RecentsFilter` and `RecentsScreen`'s filter chip/tab bar to add **`Spam`** (`RecentsFilter.SPAM` — displaying suspected, confirmed, user-reported, and spam-blocked call entries) and **`Non-spam`** (`RecentsFilter.NON_SPAM` — displaying only non-spam, non-blocked legitimate calls) alongside `All`, `Missed`, `Contacts`, and `Blocked`, using a horizontally scrollable row (`LazyRow` / `horizontalScroll`) so chips never clip on `360dp` or `411dp` viewports.
4. Requirement 4 — Settings Toggle to Hide Blocked & Spam Calls from the `"All"` Tab:
   - Add a persisted boolean setting in `SettingsRepository` (`hideBlockedAndSpamInAllRecents: Boolean`, default `false` so existing `All` tab behavior and tests remain unchanged unless enabled) surfaced in `SettingsScreen` (and optionally `BlockedNumbersScreen`).
   - When `hideBlockedAndSpamInAllRecents == true`, filter out all `BLOCKED` calls and all `SPAM`-flagged calls from `RecentsFilter.ALL` in `CallLogGrouper` / `MainViewModel` so neither blocked nor spam calls appear in the `"All"` tab at all (while still remaining accessible in the `"Spam"` and `"Blocked"` tabs).
5. Requirement 5 — Speed-Dial Card: Remove Inline Contact Suggestions & Add Contact Picker:
   - In every Speed-Dial slot editor card (`SettingsScreen` `"Speed dial <digit>"` dialog shown in the attached screenshot AND `DialpadSheet` `"Speed dial <digit>"` assignment dialog):
     - Completely remove the inline list of contact suggestions from inside the Speed-Dial card.
     - Add a clear **"Select from contacts"** button (`speed_dial_select_contact_button`) inside the card that opens a dedicated searchable contact picker dialog/sheet (`speed_dial_contact_picker_dialog`) over the user's saved contacts (supporting search filtering and multi-number contact selection) to populate `Phone number` and `Label`, while retaining manual `Phone number` / `Label (optional)` editing, Clear/Remove (when assigned), `Cancel`, and `Save`.
6. Non-Regression Invariants (MUST NOT BREAK):
   - All `119` existing unit, integration, and Robolectric Compose UI / native pixel-render tests across all `18` suites MUST continue passing (`MyPhone` app/launcher icon label, pure white `#FFFFFF` `InCallScreen` & pure white in-call dialogs with `isForceDarkAllowed == false` and `DialogProperties(usePlatformDefaultWidth = false)`, anti-pocket-pickup `IncomingCallSwipeBar`, `IN_CALL_SERVICE_RINGING=false` continuous OS ringing, emergency/outgoing never-blocked guarantees, SAF `.json` block-rule export/import, non-destructive `AppDatabaseHelper` migration preserving all existing data, and zero `INTERNET` permission in `AndroidManifest.xml`).

### Detected Root Build & Test Commands
- Fast syntax/typecheck/build: `./gradlew :app:compileDebugKotlin` (Phase 1 must confirm and record exact command in `.workflow/change-code-plan.md`)
- Unit / integration tests: `./gradlew testDebugUnitTest` (Phase 1 must confirm and record exact command in `.workflow/change-code-plan.md`)
- UI / e2e tests: `./gradlew testDebugUnitTest` (Robolectric Compose UI tests run via Gradle; no separate e2e manifest in root — Phase 1 must confirm and record exact command in `.workflow/change-code-plan.md`)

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
  3. Exact UI `data-testid` selectors (whenever UI changes apply).
  4. Verified fast syntax/typecheck/build command and exact unit/integration/e2e test commands.
  5. Itemized `- [ ]` acceptance checklist mapped 1:1 to every spec requirement.
- `phase("Phase 2: Initial Implementation")` (`MODEL_CODER`):
  Start in a clean context, read `.workflow/change-code-plan.md`, implement the planned code and `data-testid` selectors, mark implemented checklist items `[x]`, and run the fast syntax/typecheck/build command (fixing any build/type errors) before calling `finish`.
- `phase("Phase 3: Spec-Anchored Test Suite")` (`MODEL_HIGH`):
  Start in a clean context, read the Target Feature Specification and `.workflow/change-code-plan.md` contracts, and write high-coverage unit, functional, edge-case, integration, and UI/e2e tests anchored STRICTLY to the feature spec rather than copying Phase 2 implementation bugs. Include stress/load tests ONLY if explicit load/throughput/latency targets appear in the Target Feature Specification. Write every test file path to `.workflow/locked-tests.json` (`{"locked_tests": [...]}`). Have the Python coordinator snapshot `.workflow/locked-tests.json` file contents/hashes and capture an initial non-destructive git checkpoint (excluding `.workflow/`).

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
2. Best-checkpoint rollback: Update `best_checkpoint` (non-destructive git tree/stash snapshot excluding `.workflow/`) whenever `failing_test_count < best_failures`. If a fix increases failures (`failing_test_count > best_failures`), immediately revert workspace files (excluding `.workflow/`) to `best_checkpoint`.
3. Single stall escalation: Track consecutive `MODEL_CODER` passes stalled on the same `failing_test_count`. If `MODEL_CODER` stalls twice on the same failure count, run AT MOST ONE `MODEL_HIGH` direct-code-fix escalation pass (still enforcing `.workflow/locked-tests.json` protection and fast build/typecheck), then re-run Phase 4.
4. Blocked report & clean stop: If failures persist once the retry budget is exhausted or after the single `MODEL_HIGH` escalation pass fails to resolve/reduce them, restore `best_checkpoint` if healthier, write `.workflow/blocked-report.md` (summary of remaining failures, verbatim stack trace excerpts, fixes tried, and recommended manual resolution), and stop immediately.
