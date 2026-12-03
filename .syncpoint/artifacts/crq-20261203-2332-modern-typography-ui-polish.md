/run-workflow
Orchestrate the feature below by writing a Python `run_workflow` script (e.g., in `.workflow/orchestrate.py` or the conversation scratch directory) and calling `run_workflow(ScriptPath=..., Description=...)` immediately. Do NOT scan source directories, implement feature code, or run test suites directly in this parent turn.

### Target Feature Specification
Give the UI a general polish using beautiful typography and make the UI look modern and cool. Make sure you don't break any existing functionality, though. 

Once done, commit, push, and create a new release in GitHub.

Resolved Design, Typography & Non-Regression Requirements (100% Offline, Zero `INTERNET` Permission & Zero Regression on All 177 Existing Tests Across 25 Suites):
1. Expressive Modern Typography System (`ui/theme/Type.kt` & `Theme.kt` — 100% Offline):
   - Craft a cohesive, editorial Material 3 Expressive typography scale (`MyPhoneTypography`) with clear visual hierarchy across `displayLarge`/`Medium`/`Small`, `headlineLarge`/`Medium`/`Small`, `titleLarge`/`Medium`/`Small`, `bodyLarge`/`Medium`/`Small`, and `labelLarge`/`Medium`/`Small`:
     - Tight, refined negative letter-spacing on large display/headline titles, balanced medium/semibold weights on section headers and interactive controls, and generous readable line heights on body copy, transcriptions, and call notes.
     - Enable OpenType tabular lining figures (`fontFeatureSettings = "tnum"`) on dialpad digits, phone numbers, live call duration timers, call log timestamps/counts, and Call Insights metrics so numerals align cleanly and never jitter during live timers.
     - Keep 100% offline (either bundled local font resources under `res/font/` with clean system fallback or curated offline platform geometric/humanist font families + OpenType feature settings — NEVER add Play Services downloadable font providers or `INTERNET` permission).
2. Modern Material 3 Surface, Shape, Avatar & Card Polish (`ui/theme/Color.kt`, `Theme.kt`, `ui/components/ContactAvatar.kt`, and Screen Surfaces):
   - Introduce a cohesive `Shapes` token scale (`MyPhoneShapes` wired into `MaterialTheme`) and modern surface tonal hierarchy (`surfaceContainerLowest` through `surfaceContainerHigh`, subtle `outlineVariant` hairline borders, smooth rounded `24.dp`–`28.dp` modal/sheet/card corners, and grouped `16.dp`–`20.dp` settings/list containers) across Light, Dark, and Android 12+ Dynamic Color themes.
   - Upgrade `ContactAvatar` with refined modern tonal palettes, subtle inner ring border, and crisp centered monogram typography.
   - Polish visual presentation across all screens while keeping every interactive label, semantics node, and `Modifier.testTag` intact:
     - `MainPhoneScreen`: Sleek floating pill search bar, refined `v${BuildConfig.VERSION_NAME}` pill badge, polished active-call return banner, and crisp Material 3 `NavigationBar` styling.
     - `FavoritesScreen` & `ContactsScreen` (`ContactDetailSheet`): Elevated modern favorite tiles, crisp `A`–`Z` sticky/section overline headers, and grouped card sections + quick-action pills in `ContactDetailSheet`.
     - `RecentsScreen`: Clean date-bucket overlines (`Today`, `Yesterday`, `Older`), modern call row cards with crisp tabular timestamps, refined SIM / Spam / Note / Reminder badges, smooth expandable action bar, and polished horizontally scrollable filter chips (`All`, `Missed`, `Contacts`, `Spam`, `Non-spam`, `Blocked`).
     - `DialpadSheet`: Expressive tabular numeral keys (`0`–`9`, `*`, `#`), refined `ABC`–`WXYZ` sublabel tracking, tactile rounded/pill key buttons, and prominent Call button — strictly maintaining compact `< 680dp` (`360x640`) vertical fit so zero keys or actions clip.
     - `VoicemailScreen`, `BlockedNumbersScreen`, `SettingsScreen`, & `CallInsightsScreen`: Grouped modern section cards, clean typographic overlines, polished stat/progress visuals in `CallInsightsScreen` and `VoicemailScreen`, while keeping `"Blocked numbers & patterns"` header and rule rows visible in `BlockedNumbersScreen` Tab 0's initial viewport.
     - `InCallScreen`: Refined caller display typography, tabular live call timer (`tnum`), crisp status & SIM pills, tactile circular/squircle control buttons, and sleek `IncomingCallSwipeBar` polish — while STRICTLY preserving pure `#FFFFFF` (`0xFFFFFFFF`) background across outer `24.dp` margins and interior pixels (`InCallScreenPixelRenderTest`), WCAG AA `>= 4.5:1` foreground contrast (`ComposeUiScreensTest`), `isForceDarkAllowed == false`, pure-white `Color.White` modal `AlertDialog` containers, and `360x640` vertical fit (`NonPixelCompatibilityUiTest`).
3. Non-Regression & Post-Workflow Release Invariants:
   - All `177` existing unit, integration, and Robolectric Compose UI / native pixel-render tests across all `25` suites MUST continue passing (`0` failures, `0` errors, `0` skipped), plus new tests verifying `MyPhoneTypography` (`tnum` tabular numerals & hierarchy), `MyPhoneShapes`, Light/Dark theme rendering, and `360x640` + `411x914` UI polish without viewport regressions.
   - Do NOT run version bumps, `./scripts/publish-release.sh`, `git commit`, `git push`, or `gh release create` inside child workflow phases; once `run_workflow` exits green, the parent coordinator cleans up `.workflow/`, archives this CRQ to `.syncpoint/artifacts/`, bumps `version.properties` & `README.md`, runs `./scripts/publish-release.sh`, commits, pushes to `origin/main`, tags, and publishes the new GitHub Release.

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
