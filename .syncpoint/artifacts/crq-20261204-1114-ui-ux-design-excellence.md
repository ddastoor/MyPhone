/run-workflow
Orchestrate the feature below by writing a Python `run_workflow` script (e.g., in `.workflow/orchestrate.py` or the conversation scratch directory) and calling `run_workflow(ScriptPath=..., Description=...)` immediately. Do NOT scan source directories, implement feature code, or run test suites directly in this parent turn.

### Target Feature Specification
# Phone App – UI/UX Design Excellence, Visual Polish & Refinement

Your task is to elevate the existing Android Phone application into a beautifully designed, modern, premium-quality Android application.

I want exceptional attention to UI/UX design, visual aesthetics, consistency, usability and overall presentation.

**IMPORTANT: This is an existing, working application. Your first priority is to preserve all existing functionality. Do not break, remove, modify or compromise any existing features, business logic, workflows, telephony operations, contact handling, call handling, permissions, persistence or integrations while improving the UI.**

This is a UI/UX refinement exercise, not an opportunity to rewrite the application or change how its features work.

## 1. Mandatory First Step: Inspect the Entire Existing Application

**Before making ANY code changes, thoroughly inspect the existing application and its entire UI.**

This is a mandatory requirement.

1. Explore the complete application and identify every screen, tab, menu, dialog, bottom sheet and other UI component.
2. Navigate through all available screens and important interaction states.
3. Capture screenshots of every existing screen, including important variations and states wherever practical.
4. Examine the screenshots carefully to understand the existing visual design, layout, colour scheme, spacing, typography and component placement.
5. Understand how the different screens relate to each other and how users navigate between them.
6. Identify existing design elements that should be retained and areas that need visual improvement.
7. Understand the existing application architecture and identify which components can be safely modified.

Do not inspect only the home screen or the main dialler screen. Inspect the entire application, including contacts, call history, incoming-call screens, active-call screens, settings and secondary features.

Use the screenshots as a baseline for the redesign.

Before implementation, establish a consistent visual design system that can be applied across all screens.

Do not start changing code until this inspection is complete.

## 2. Overall Design Philosophy

Adopt a modern, minimalist, elegant and refined design language.

The interface should be:
- Clean, uncluttered and visually pleasing.
- Modern without being unnecessarily flashy.
- Sophisticated without being complicated.
- Intuitive, with minimal cognitive load.
- Consistent throughout every screen and interaction.
- Visually rich enough to feel premium, but never overcrowded.

Every screen should feel intentional. Avoid generic-looking layouts, amateur design patterns, excessive borders, unnecessary decoration and inconsistent spacing.

The application should feel like a professionally designed commercial Android phone application.

## 3. Visual Design Language

Establish a cohesive visual design system and apply it consistently throughout the application.

### Typography
- Use beautiful, modern, highly readable typography.
- Establish a clear hierarchy between screen titles, section headings, contact names, phone numbers, call details and secondary information.
- Use appropriate font weights and sizes.
- Avoid excessively small text.
- Pay particular attention to readability and visual balance.

### Colours
- Use a carefully selected, harmonious colour palette.
- Establish a distinctive but restrained accent colour.
- Use subtle variations in surface colours to establish hierarchy.
- Avoid excessive use of bright, saturated colours.
- Ensure excellent contrast and accessibility.
- Use colours consistently to communicate meaning and importance.
- Use colour meaningfully for incoming calls, outgoing calls, missed calls and other relevant call states.

### Spacing and Layout
- Use a consistent spacing system throughout the application.
- Give elements sufficient breathing room.
- Maintain balanced margins and padding.
- Align elements carefully.
- Avoid cramped layouts and unnecessarily large empty spaces.
- Ensure the interface looks equally good on different Android screen sizes.

### Shapes and Surfaces
- Use tasteful rounded corners where appropriate.
- Use subtle elevation and shadows sparingly.
- Prefer clean surfaces and carefully differentiated backgrounds.
- Avoid excessive outlines, dividers and card containers.
- Make the overall composition feel light and contemporary.

## 4. Dialler Experience

Give particular attention to the dialler interface.

The dialler should be elegant, intuitive, comfortable and visually balanced.

- Design a beautiful and clearly organised numeric keypad.
- Ensure numbers are large, readable and comfortably positioned.
- Use appropriate spacing between keypad buttons.
- Give buttons tasteful shapes and visual feedback.
- Make the call button visually prominent without being excessively flashy.
- Ensure the delete and backspace controls are intuitive.
- Display entered phone numbers clearly.
- Handle long phone numbers gracefully.
- Make the dialler comfortable to use with one hand.
- Ensure the keypad works correctly with different screen sizes.
- Preserve all existing dialling and number-entry functionality.

The dialler should feel like a carefully designed part of a premium phone application, not a generic numeric keypad.

## 5. Contacts and Call History

Make the contacts and call history experiences particularly polished.

### Contacts
- Display contact names clearly and prominently.
- Use attractive contact avatars or initials where appropriate.
- Maintain consistent avatar sizing and styling.
- Handle contacts without photographs elegantly.
- Present phone numbers and secondary information neatly.
- Make contact actions easy to discover.
- Ensure long contact names and numbers are handled gracefully.

### Call History
- Create a clean, readable call history layout.
- Clearly distinguish incoming, outgoing and missed calls.
- Use appropriate and consistent call-type icons.
- Display timestamps and dates elegantly.
- Make repeated calls and multiple call entries easy to understand.
- Ensure contact names and phone numbers are presented with appropriate visual hierarchy.
- Make call history actions intuitive and accessible.
- Avoid unnecessarily cluttered call history entries.

## 6. Incoming Call and Active Call Experience

Pay exceptional attention to the incoming-call and active-call interfaces.

These are among the most important experiences in a phone application.

### Incoming Calls
- Make the incoming-call screen visually polished and immediately understandable.
- Give the caller's name or phone number appropriate prominence.
- Display contact photographs attractively where available.
- Make answer and decline controls visually distinct.
- Ensure controls are easy to reach and operate.
- Provide clear visual feedback for interactions.
- Ensure the interface remains usable across different screen sizes.

### Active Calls
- Design a clean and elegant in-call interface.
- Make the caller's name and phone number clearly visible.
- Display call duration in an unobtrusive but readable manner.
- Make mute, speaker, keypad, hold and other supported controls easy to identify.
- Ensure the end-call button is visually distinguishable.
- Use consistent icons and spacing.
- Provide clear feedback when controls are activated.
- Keep the active-call interface uncluttered and easy to use.

**Do not compromise the reliability, responsiveness or functionality of incoming-call handling or active-call controls for visual improvements.**

## 7. Navigation and Interaction Design

Navigation should be immediately understandable and effortless.

- Make primary actions easy to discover and access.
- Use intuitive navigation patterns.
- Ensure important controls are consistently positioned.
- Use recognisable icons with consistent visual styling.
- Avoid unnecessary steps to accomplish common tasks.
- Make interactive elements visually distinguishable from static content.
- Provide appropriate visual feedback for taps, selections and other interactions.

Every interaction should feel deliberate, smooth and responsive.

## 8. Icons and Graphics

Pay particular attention to icon quality.

- Use a consistent, professionally designed icon family.
- Prefer clean, modern, easily recognisable icons.
- Maintain consistent icon sizes, stroke weights and alignment.
- Avoid mixing unrelated icon styles.
- Avoid emoji as substitutes for interface icons.
- Ensure icons have appropriate spacing and touch targets.
- Use subtle visual treatments where they improve clarity.

## 9. Micro-interactions and Animations

Introduce tasteful, subtle animations that make the application feel alive and polished.

Examples include:
- Smooth screen transitions.
- Subtle button press feedback.
- Animated selection indicators.
- Smooth expansion and collapse of sections.
- Elegant dialog and bottom-sheet transitions.
- Natural transitions between different interface states.
- Appropriate loading and progress animations.
- Subtle keypad button feedback.
- Smooth transitions between dialler, contacts and call history.

Animations must be fast, purposeful and unobtrusive.

Avoid excessive animations, unnecessary motion and anything that compromises responsiveness or accessibility.

Never allow animations to delay call answering, call termination or other time-sensitive telephony operations.

## 10. Dark Mode and Light Mode

Provide excellent visual experiences in both light and dark themes, where supported by the application requirements.

Dark mode must be deliberately designed rather than simply achieved by inverting colours.

Pay attention to:
- Background and surface differentiation.
- Text contrast and readability.
- Accent colour consistency.
- Dividers and subtle elevation.
- Dialogs, menus and bottom sheets.
- Selected, pressed, disabled and inactive states.
- Dialler keypad visibility.
- Incoming and active call screen readability.

Both themes should feel equally polished and complete.

## 11. Component Consistency

Create reusable UI components and establish consistent design conventions.

Buttons, input fields, cards, menus, dialogs, bottom sheets, navigation elements, tabs, lists, contact avatars, keypad buttons and other components should share a common design language.

Do not independently style individual screens in isolation.

A user should immediately recognise that every screen belongs to the same application.

## 12. Empty States, Loading States and Error States

Do not neglect screens or situations that users encounter less frequently.

Design attractive and helpful:
- Empty call history.
- Empty contacts or favourites views.
- Loading indicators.
- Error messages.
- Permission-related screens.
- Confirmation dialogs.
- Disabled states.
- Success feedback.
- No-results states.
- Unavailable contact information.
- Unrecognised or unknown caller states.

These should feel like an integral part of the application, not afterthoughts.

Use concise, friendly language and helpful visual cues.

## 13. Android-Native Experience

Respect Android conventions and provide a genuinely native-feeling experience.

- Respect system status bar and navigation bar insets.
- Handle edge-to-edge layouts correctly.
- Support different screen sizes and display densities.
- Respect system font scaling.
- Provide sufficiently large touch targets (preferably at least 48dp).
- Support Android back navigation correctly.
- Ensure the keyboard does not obscure important interface elements.
- Use native-feeling dialogs, menus, sheets and transitions.
- Avoid layouts that look like a web application squeezed into an Android screen.

Follow Material Design 3 principles where appropriate, but do not blindly use default Material components if a more refined implementation would improve the experience.

Pay particular attention to Android telephony requirements and system-level integration.

## 14. Attention to Detail

Pay attention to the little things that distinguish an excellent application from an average one.

Examples:
- Precise alignment of text and icons.
- Consistent baseline alignment.
- Balanced visual weight.
- Appropriate line heights.
- Well-designed separators.
- Consistent corner radii.
- Proper text truncation.
- Elegant handling of long contact names and phone numbers.
- Thoughtful touch feedback.
- Smooth scrolling.
- Consistent positioning of floating action buttons and other controls.

No screen should look unfinished or neglected.

## 15. Important Implementation Rules – Do Not Break Existing Functionality

This is extremely important.

Before making any modifications:

1. Inspect the existing application architecture and codebase.
2. Understand all existing screens, navigation and workflows.
3. Identify all existing functionality and how the different components interact.
4. Understand the existing telephony implementation, call-state handling and contact-management logic.
5. Identify all existing permissions, system integrations and background behaviours.

While implementing UI improvements:

- Preserve every existing feature.
- Do not remove features or simplify workflows just to make the interface look cleaner.
- Do not change existing business logic.
- Do not break making or receiving calls.
- Do not break incoming-call notifications or call presentation.
- Do not break active-call controls.
- Do not break contact access, contact lookup or contact management.
- Do not break call history recording or retrieval.
- Do not change existing permissions or application capabilities.
- Do not break any existing search, filtering, selection or other actions.
- Do not alter existing automatic behaviours or user-configurable settings.
- Do not introduce unnecessary dependencies.
- Avoid performance-heavy visual effects.
- Keep the application responsive and efficient.
- Ensure all interactive controls actually work.
- Do not introduce decorative controls that look functional but do nothing.

**Make the UI changes around the existing functionality, not at the expense of it.**

If a particular design improvement requires changes to existing code, make the smallest safe change possible and verify that the original behaviour remains intact.

Do not interfere with Android's required telephony permissions, default dialler requirements, Telecom APIs, call lifecycle management or other system-level integrations.

## 16. Final Quality Audit

After implementation, review the entire application as if you were conducting a professional UI/UX design review.

Compare the finished application against the original screenshots.

Inspect every screen, not just the home screen.

Look for:
- Inconsistent styling.
- Poor spacing or alignment.
- Awkward typography.
- Cluttered layouts.
- Inconsistent icons.
- Unattractive dialogs.
- Poorly designed empty states.
- Broken or missing animations.
- Visual inconsistencies between light and dark themes.
- Elements that look out of place.
- Poor usability of the dialler.
- Inconsistent contact and call history layouts.
- Any regression in existing functionality.

Fix these issues before considering the work complete.

Test the important existing workflows after the UI changes, including making calls, receiving calls, answering and declining calls, using in-call controls, navigating contacts and viewing call history.

## 17. Ultimate Objective

Deliver an Android Phone application that feels modern, elegant, premium, cohesive and exceptionally well thought out.

I want something that is genuinely pleasurable to look at and use every day.

It should have the visual refinement of a professionally designed commercial Android application, with a clean and understated aesthetic.

The dialler, contacts, call history, incoming-call screen and active-call interface should all feel like parts of one beautifully designed product.

**Preserve functionality. Preserve reliability. Elevate the entire visual experience.**

Do not merely make the application look acceptable. Strive for an outstanding finish.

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
