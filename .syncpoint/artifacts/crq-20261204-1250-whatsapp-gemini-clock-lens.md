/run-workflow
Orchestrate the feature below by writing a Python `run_workflow` script (e.g., in `.workflow/orchestrate.py` or the conversation scratch directory) and calling `run_workflow(ScriptPath=..., Description=...)` immediately. Do NOT scan source directories, implement feature code, or run test suites directly in this parent turn.

### Target Feature Specification
Build out all four convenience & productivity integration suites (**1. WhatsApp & WhatsApp Business**, **2. Google Gemini App**, **3. Default Clock App & Offline Time-Zone Guard**, and **4. Google Lens Two-Way Camera/OCR & vCard Bridge**) without breaking any existing functionality.

#### Detailed Self-Contained Specification & Non-Regression Guardrails

**Global Privacy & Non-Regression Invariants (Mandatory Across All 4 Suites):**
- **Zero `INTERNET` Permission:** `app/src/main/AndroidManifest.xml` MUST NOT declare `android.permission.INTERNET` or introduce external cloud/network dependencies. Every parser, time-zone resolver, prompt builder, and vCard/OCR handler runs 100% on-device and hands off to external apps solely via safe Android `Intent`s and `FileProvider`.
- **Graceful External-App Fallbacks:** Every external `Intent` launch (`startActivity`) MUST be wrapped in `runCatching` with `PackageManager` resolution checks and clean fallbacks (`Intent.createChooser(...)`, SMS fallback, clipboard copy, or user-visible Toast/Snackbar feedback — never throwing unhandled `ActivityNotFoundException` on minimal ROMs or Robolectric).
- **Zero Regression on All 223 Existing Tests Across 30 Suites:** Preserve 100% of existing `ROLE_DIALER` and `ROLE_CALL_SCREENING` manifest contracts, all existing `Modifier.testTag`s, default parameter values on all modified data classes and `@Composable` functions, pure `#FFFFFF` `InCallScreen` background & outer `24.dp` margins (`isForceDarkAllowed == false`), `360x640` compact fit on `DialpadSheet` and `InCallScreen`, `BlockedNumbersScreen` Tab 0 rule viewport visibility, `MainPhoneScreen` default tab `"Contacts"` semantics node count, and `MainActivity` direct-utility-launch guard (skipping startup role/permission prompts when launched via share/import intents).

---

#### 1. WhatsApp & WhatsApp Business Deep Integrations (`com.whatsapp` & `com.whatsapp.w4b`)
- **"Decline Call with WhatsApp" on Incoming Calls:**
  - Extend `DirectChatHelper` with `buildWhatsAppMessageUri(rawNumber: String, message: String, defaultCountryIso: String = "US"): String` (`whatsapp://send?phone=<digits>&text=${Uri.encode(message)}`) and `launchWhatsAppWithMessage(...)` supporting both `com.whatsapp` and `com.whatsapp.w4b` (WhatsApp Business), falling back cleanly to pre-filled SMS (`smsto:` with `sms_body`) if WhatsApp is not installed.
  - Inside `InCallScreen`'s incoming-call Quick-Decline SMS dialog (keeping pure `Color.White` dialog styling), add a **"Send via WhatsApp"** toggle (`testTag = "incall_decline_via_whatsapp_switch"`, default `false` so existing SMS decline tests behave identically by default). When enabled, selecting a quick-decline response declines the incoming call and launches WhatsApp pre-filled with that exact quick response (including busy Calendar responses) for the caller's number.
- **1-Tap WhatsApp Voice & Video Call + Post-Call Unanswered Nudge:**
  - Implement `WhatsAppIntegrationHelper` inspecting `ContactsContract.Data` for `vnd.android.cursor.item/vnd.com.whatsapp.voip.call` and `vnd.android.cursor.item/vnd.com.whatsapp.video.call` across `com.whatsapp` and `com.whatsapp.w4b`, falling back cleanly to opening the contact's WhatsApp chat (`whatsapp://send?phone=<digits>`) or a polite Toast if unavailable.
  - Surface a **WhatsApp Call** action (`testTag = "contact_action_whatsapp_call"`) in `ContactDetailSheet` (`ContactsScreen.kt`), and add a **"Try on WhatsApp"** action chip (`testTag = "followup_action_try_whatsapp"`) on `post_call_followup_card` (`MainPhoneScreen.kt`) with pre-filled context when following up on a call.
- **Contextual Pre-Filled WhatsApp Templates & `.vcf` vCard Sharing:**
  - In `DirectChatDialog`, add optional 1-tap quick message template chips (`testTag = "direct_chat_template_call_back"`, `testTag = "direct_chat_template_note"`, `testTag = "direct_chat_template_address"`) that pre-populate `&text=...` (for WhatsApp) or `sms_body` (for SMS), e.g., `"Tried calling you just now — please call back when free"`, plus latest Call Note or Contact address when present.
  - Implement a pure RFC-compliant `VCardCodec` (`exportVCard` + `parseVCards`, vCard 3.0 supporting `FN`, `TEL`, `EMAIL`, `ADR`, `NOTE`) and expose **"Share Contact (.vcf)"** (`testTag = "contact_action_share_vcard"`) in `ContactDetailSheet`, sharing via `FileProvider` (`text/x-vcard`, targeting WhatsApp if requested or `Intent.createChooser` with `FLAG_GRANT_READ_URI_PERMISSION`).

---

#### 2. Google Gemini App Handoffs (`com.google.android.apps.bard` — Zero Network in MyPhone)
- **`GeminiPromptHelper` (100% Local Prompt Builder & Safe Launcher):**
  - Implement `GeminiPromptHelper` targeting `com.google.android.apps.bard` (`Intent.ACTION_SEND`, `type = "text/plain"`, `EXTRA_TEXT = prompt`), copying the prompt to `ClipboardManager` simultaneously for convenience and falling back cleanly to `Intent.ACTION_ASSIST` or `Intent.createChooser(...)` when Gemini is not installed.
- **"Summarize / Draft Follow-Up in Gemini":**
  - Build structured follow-up drafting prompts from local Call Notes, Call Dossier summary, or Voicemail transcription (*"Turn these call notes with <Name> into a clear follow-up message and bulleted action items:\n..."*).
  - Expose **"Draft with Gemini"** on `ContactDetailSheet` (`testTag = "contact_action_gemini_summary"`), `post_call_followup_card` (`testTag = "followup_action_gemini"`), and `VoicemailScreen` expanded/item actions (`testTag = "voicemail_action_gemini_summary"`).
- **"Prep Me for This Call" (Pre-Call Briefing):**
  - Build a pre-call briefing prompt combining pinned Call Notes, last-call summary, and upcoming Calendar meeting title (when present).
  - Expose **"Prep in Gemini"** on `ContactDetailSheet` (`testTag = "contact_action_gemini_prep"`) and on `next_meeting_dialin_card` (`testTag = "meeting_dialin_gemini_prep"`).
- **"Analyze Scam Pattern in Gemini" (Sanitized Privacy-First Prompt):**
  - Build a sanitized scam-check prompt (`buildSanitizedScamCheckPrompt`) that strips personal saved-contact names/notes and includes only the anonymized dialing prefix/country pattern, local `SpamProtectionEngine` reason/category, or voicemail transcript text.
  - Expose **"Check Scam in Gemini"** (`testTag = "recent_action_gemini_scam_check"`) in `RecentsScreen` expanded actions when an entry is flagged as spam or unknown/international.

---

#### 3. Default Clock App Alarms & Offline International Time-Zone Guard
- **"Unmissable Audible Clock Alarm" (`AlarmClock.ACTION_SET_ALARM`):**
  - Extend `WorkspaceActionsHelper` with `buildClockAlarmIntent(hour: Int, minute: Int, message: String, vibrate: Boolean = true, skipUi: Boolean = false): Intent` (`AlarmClock.ACTION_SET_ALARM`, `EXTRA_HOUR`, `EXTRA_MINUTES`, `EXTRA_MESSAGE`, `EXTRA_VIBRATE`, `EXTRA_SKIP_UI`) and `launchClockAlarm(...)`.
  - Add an optional **"Also set audible Clock alarm"** switch (`testTag = "callback_reminder_clock_alarm_switch"`, default `false`) in `CallbackReminderDialog` so confirming a callback reminder also dispatches `AlarmClock.ACTION_SET_ALARM` for the chosen reminder's local `hour` and `minute`.
- **Offline International Time-Zone Guard (`CountryTimeZoneResolver`) + "Set 9 AM Clock Alarm":**
  - Implement a pure, unit-testable `CountryTimeZoneResolver` mapping 40+ international dialing prefixes (`+1`, `+44`, `+33`, `+49`, `+34`, `+39`, `+41`, `+31`, `+46`, `+971`, `+966`, `+974`, `+65`, `+60`, `+66`, `+81`, `+82`, `+86`, `+852`, `+61`, `+64`, `+91`, `+94`, `+977`, `+27`, `+55`, etc.) to primary `ZoneId` + country label, computing destination local time, whether it is off-hours (`localHour < 8 || localHour >= 22`), and converting **next 09:00 destination time** into the user's local `ZoneId` `(hour, minute)` for `AlarmClock.ACTION_SET_ALARM`.
  - Surface a compact single-line off-hours warning pill in `DialpadSheet` (`testTag = "dialpad_timezone_guard_banner"`, shown ONLY when dialed number resolves to a foreign time zone currently in off-hours, preserving `360x640` keypad layout!) and in `ContactDetailSheet` (`testTag = "contact_timezone_guard_card"`), complete with a 1-tap **"Set 9 AM Alarm"** action (`testTag = "timezone_set_morning_alarm_button"`).

---

#### 4. Google Lens (`com.google.ar.lens`) — Two-Way Camera/OCR & Business Card Bridge
- **Outbound "Scan with Google Lens" Launcher (`GoogleLensHelper`):**
  - Implement `GoogleLensHelper` launching Google Lens (`com.google.ar.lens` launch intent or `com.google.android.googlequicksearchbox` Lens URI `googleapp://lens`, falling back gracefully with a friendly Toast/camera fallback if Lens is not installed).
  - Add a compact **Scan with Lens** icon button on `MainPhoneScreen`'s search bar (`testTag = "search_bar_lens_button"`, >= 48.dp touch target or standard `IconButton` without crowding the `v<VERSION_NAME>` badge) and inside `CreateEditContactDialog` (`testTag = "contact_dialog_scan_lens_button"`).
- **Inbound Share from Google Lens / Circle-to-Search / Files → MyPhone Smart Business Card & `.vcf` Importer (`ShareImportActivity`):**
  - Implement a pure, unit-testable **`BusinessCardOcrParser`** that parses raw multi-line OCR text blocks shared from Google Lens (extracting candidate Display/Company Name, primary & secondary phone numbers + extensions via `SmartDialClipParser`, Email address, Street/Postal Address, and remaining raw notes) and also supports `.vcf` text/streams via `VCardCodec.parseVCards`.
  - Register exported `ShareImportActivity` in `AndroidManifest.xml` handling:
    - `android.intent.action.SEND` (`mimeType = "text/plain"`, `mimeType = "text/x-vcard"`, `mimeType = "text/vcard"`)
    - `android.intent.action.VIEW` (`mimeType = "text/x-vcard"`, `mimeType = "text/vcard"`)
    while keeping `MainActivity`'s `ROLE_DIALER` filters untouched!
  - Route parsed contact/number payloads into `MainActivity` (skipping startup role/permission prompts via `isDirectUtilityLaunch`) to open a polished **Import Scanned Card / Contact** dialog (`testTag = "shared_contact_import_dialog"`) pre-filled with Name, Phone, Email, Address, and optional Temporary Contact TTL (`Permanent`, `24 hours`, `3 days`, `7 days`), offering 1-tap **Save Contact** (`testTag = "shared_import_save_button"`), **Dial** (`testTag = "shared_import_dial_button"`), and **WhatsApp** (`testTag = "shared_import_whatsapp_button"`).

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
  5. Itemized `- [ ]` acceptance checklist mapped 1:1 to every spec requirement.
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
