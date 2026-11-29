import glob
import json
import os
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

ROOT = WORKSPACES[0]
WF_DIR = os.path.join(ROOT, ".workflow")
FAIL_DIR = os.path.join(WF_DIR, "failures")
PLAN_PATH = os.path.join(WF_DIR, "change-code-plan.md")
LOCKED_PATH = os.path.join(WF_DIR, "locked-tests.json")
BLOCKED_REPORT_PATH = os.path.join(WF_DIR, "blocked-report.md")

SPEC = """ok build out features 1,2,3,4,5, 6 above but for option 2 it should be an optional toggle and also include the "strictly all" option. Make sure you don't break existing functionality !!!

Resolved Feature Definitions (India +91 + Worldwide 100% Offline Compatibility & Zero Regression on Existing 88 Tests):
1. Feature 1 — One-Tap "Smart Series Blocker" from Recents:
   - When tapping "Block / Pattern" on a call in RecentsScreen, present a smart blocking dialog/sheet offering instant one-tap presets derived from that caller's number (compatible with India +91, 0-trunk STD prefixes, 140*/1600* telemarketer headers, and 65+ international E.164 country codes via PhoneNumberNormalizer): (a) Exact number, (b) Block last 4 digits (????), (c) Block series prefix (*), plus custom pattern editing.
   - Display a live impact preview before saving: count of matching recent call log entries and count of saved contacts that would match (with a clear warning if >0 saved contacts match).
2. Feature 2 — Optional Repeat-Caller Breakthrough Toggle & Blocking Schedule Mode (Including "Strictly All"):
   - Repeat-Caller Breakthrough (OPTIONAL toggle in SettingsRepository / SettingsScreen & BlockedNumbersScreen, default false so existing behavior is unchanged unless enabled): when enabled, if the same incoming caller (normalized handle) previously called and was blocked/missed within the last 3 minutes (180_000 ms), allow the repeat call through instead of blocking wildcard/unknown calls; when disabled (false), never bypass on repeat calls.
   - Blocking Schedule Mode (OPTIONAL mode selector in SettingsRepository / SettingsScreen & BlockedNumbersScreen, defaulting to STRICTLY_ALL): must explicitly include "Strictly All" (STRICTLY_ALL — enforce blocking rules 24/7 at all times) alongside optional time-windowed modes (NIGHT_HOURS 22:00-07:00, WORK_HOURS 09:00-18:00, and CUSTOM configurable start/end minutes-of-day) evaluated cleanly in CallBlockingEvaluator with injectable currentMinuteOfDay for deterministic unit testing.
3. Feature 3 — Saved IVR Action Pills on the Call Screen:
   - Allow saving, editing, and deleting named IVR DTMF shortcuts per contact/phone number (e.g., "Speak to Agent" -> ,1,,0#, "Meeting PIN" -> 492018#) persisted locally in AppDatabaseHelper (AppDatabaseHelper schema upgrade must be non-destructive CREATE TABLE IF NOT EXISTS preserving all existing v1 tables/data).
   - Surface matching IVR shortcuts as one-tap pills on InCallScreen (maintaining pure white #FFFFFF call screen styling and dark readable ink) whenever a call with that contact/number is active, sending digits via CallManager.sendDtmfSequence, and allow managing shortcuts in ContactDetailSheet.
4. Feature 4 — Flip-to-Silence & Offline Caller ID Announcer:
   - Flip-to-Silence (optional toggle in SettingsRepository / SettingsScreen, default true): uses SensorManager (Sensor.TYPE_ACCELEROMETER, zero new manifest permissions) during Call.STATE_RINGING in PhoneInCallService to detect flipping the device from face-up/tilted to flat face-down and invoke TelecomManager.silenceRinger() once per ringing call, unregistering sensor listeners immediately on silence/answer/end/destroy.
   - Offline Caller ID Announcer (mode selector in SettingsRepository / SettingsScreen: NEVER [default], HEADSET_ONLY, ALWAYS): uses on-device android.speech.tts.TextToSpeech (offline device / en-IN locale, wrapped safely in runCatching so JVM/Robolectric and TTS-less OEM ROMs never crash) during incoming ringing calls to speak "Incoming call from <Caller Name or Number>" when audio route & ringer mode permit, shutting down cleanly when ringing stops.
5. Feature 5 — In-Call Quick Scratchpad (Pinned to Call History & Searchable):
   - Add a Note action on InCallScreen opening a pure-white light-surface dialog (Color.White, InCallOnBackground) to write/edit a quick call note during a call without leaving InCallActivity.
   - Persist notes locally in AppDatabaseHelper, display notes inline on matching call rows in RecentsScreen and ContactDetailSheet (allowing add/edit/delete from Recents/Contact Details as well), and include call notes in MainPhoneScreen search results.
6. Feature 6 — Speed-Dial (2-9), Offline vCard QR Sharing, Safe Voicemail Audio & Smart Dual-SIM Controls:
   - Speed-Dial (2-9): allow assigning digits 2-9 to contacts/numbers (persisted locally, manageable in Settings / Dialpad); long-pressing 2-9 in DialpadSheet dials the assigned number or opens assignment if unassigned (preserving 1 long-press Voicemail, 0 long-press +, * -> ,, # -> ;).
   - Offline vCard QR Code Card: add a "Share QR" action in ContactDetailSheet rendering a scannable offline VCARD 3.0 QR code bitmap/canvas (pure Kotlin zero-network QR encoder, zero INTERNET permission).
   - Voicemail Playback Enhancement: in VoicemailScreen, play real MediaPlayer audio with Speaker/Earpiece toggle when a valid playable voicemail content URI exists, while gracefully falling back to the existing simulated progress scrubber when no playable URI exists (e.g., local SQLite voicemails or Indian carriers without Visual Voicemail).
   - Smart Dual-SIM Controls: show active/incoming SIM label badge on InCallScreen and RecentsScreen when PhoneAccount label metadata is present, and allow setting an optional preferred SIM per contact in ContactDetailSheet so DialerCallController / CallManager automatically uses that PhoneAccountHandle when available.
7. Non-Regression Invariants (MUST NOT BREAK):
   - All existing 88 unit & Robolectric UI/pixel-render tests MUST continue passing (MyPhone app/launcher icon label, pure white #FFFFFF InCallScreen & dialogs with isForceDarkAllowed == false, 360x640 compact layout fit, anti-pocket-pickup IncomingCallSwipeBar, IN_CALL_SERVICE_RINGING=false continuous OS ringing, emergency/outgoing never-blocked guarantees, and SAF .json block-rule export/import)."""

MODEL_HIGH = "pro"
MODEL_CODER = "flash"
MODEL_LOW = "flash_lite"

RESULT_SCHEMA = {
    "type": "object",
    "properties": {
        "status": {"type": "string"},
        "summary": {"type": "string"},
    },
    "required": ["status", "summary"],
}

NO_RELEASE_NOTE = (
    "IMPORTANT: Do NOT modify version.properties or SPEC.md, do NOT add INTERNET permission or external network dependencies, "
    "do NOT run ./scripts/publish-release.sh, and do NOT run git commit, git push, git tag, or gh release create during this workflow phase "
    "(the parent coordinator runs the release sequence after all workflow phases finish). "
    'When done, call your finish tool with JSON matching {"status": "ok", "summary": "..."}.'
)


def rel_path_valid(rel_path: str) -> bool:
    return bool(rel_path) and rel_path != ".workflow" and not rel_path.startswith(".workflow/")


def parse_porcelain_paths() -> list[str]:
    proc = subprocess.run(
        ["git", "status", "--porcelain", "-uall"],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )
    paths = []
    for line in proc.stdout.splitlines():
        if len(line) < 4:
            continue
        entry = line[3:]
        if " -> " in entry:
            entry = entry.split(" -> ", 1)[1]
        if rel_path_valid(entry):
            paths.append(entry)
    return paths


def is_tracked_in_git(rel_path: str) -> bool:
    proc = subprocess.run(
        ["git", "ls-files", "--error-unmatch", rel_path],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )
    return proc.returncode == 0


def capture_checkpoint() -> dict[str, bytes | None]:
    ckpt: dict[str, bytes | None] = {}
    for rel in parse_porcelain_paths():
        abs_p = os.path.join(ROOT, rel)
        if os.path.isfile(abs_p):
            with open(abs_p, "rb") as f:
                ckpt[rel] = f.read()
        else:
            ckpt[rel] = None
    return ckpt


def restore_checkpoint(ckpt: dict[str, bytes | None]) -> None:
    current_dirty = set(parse_porcelain_paths())
    for rel in current_dirty:
        if rel not in ckpt:
            abs_p = os.path.join(ROOT, rel)
            if is_tracked_in_git(rel):
                subprocess.run(["git", "checkout", "--", rel], cwd=ROOT, check=False)
            elif os.path.exists(abs_p):
                os.remove(abs_p)
    for rel, data in ckpt.items():
        abs_p = os.path.join(ROOT, rel)
        if data is None:
            if os.path.exists(abs_p):
                os.remove(abs_p)
        else:
            os.makedirs(os.path.dirname(abs_p), exist_ok=True)
            with open(abs_p, "wb") as f:
                f.write(data)


def snapshot_locked_tests() -> dict[str, bytes | None]:
    if not os.path.isfile(LOCKED_PATH):
        return {}
    with open(LOCKED_PATH, "r", encoding="utf-8") as f:
        data = json.load(f)
    snap: dict[str, bytes | None] = {}
    for raw_p in data.get("locked_tests", []):
        rel = os.path.relpath(os.path.join(ROOT, raw_p), ROOT) if not os.path.isabs(raw_p) else os.path.relpath(raw_p, ROOT)
        abs_p = os.path.join(ROOT, rel)
        if os.path.isfile(abs_p):
            with open(abs_p, "rb") as tf:
                snap[rel] = tf.read()
        else:
            snap[rel] = None
    return snap


def enforce_locked_tests(snapshot: dict[str, bytes | None]) -> list[str]:
    reverted = []
    for rel, expected in snapshot.items():
        abs_p = os.path.join(ROOT, rel)
        current: bytes | None = None
        if os.path.isfile(abs_p):
            with open(abs_p, "rb") as f:
                current = f.read()
        if current != expected:
            if expected is None:
                if os.path.exists(abs_p):
                    os.remove(abs_p)
            else:
                os.makedirs(os.path.dirname(abs_p), exist_ok=True)
                with open(abs_p, "wb") as f:
                    f.write(expected)
            reverted.append(rel)
    return reverted


def unchecked_plan_items() -> list[str]:
    if not os.path.isfile(PLAN_PATH):
        return ["Missing .workflow/change-code-plan.md"]
    with open(PLAN_PATH, "r", encoding="utf-8") as f:
        lines = f.read().splitlines()
    return [line.strip() for line in lines if re.match(r"^\s*-\s*\[\s\]\s+", line)]


def run_cli_tests() -> tuple[int, list[str]]:
    if os.path.isdir(FAIL_DIR):
        shutil.rmtree(FAIL_DIR)
    os.makedirs(FAIL_DIR, exist_ok=True)

    comp = subprocess.run(
        ["./gradlew", ":app:compileDebugKotlin", ":app:compileDebugUnitTestKotlin"],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )
    if comp.returncode != 0:
        combined = (comp.stdout or "") + "\n" + (comp.stderr or "")
        with open(os.path.join(FAIL_DIR, "compile.log"), "w", encoding="utf-8") as f:
            f.write(combined)
        err_count = max(1, combined.count("e: file://"))
        return err_count, ["compile.log"]

    proc = subprocess.run(
        ["./gradlew", "testDebugUnitTest"],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )

    xml_failures = 0
    trace_sections = []
    results_glob = os.path.join(ROOT, "app", "build", "test-results", "testDebugUnitTest", "TEST-*.xml")
    for xml_file in sorted(glob.glob(results_glob)):
        try:
            root = ET.parse(xml_file).getroot()
        except Exception as exc:
            trace_sections.append(f"XML parse error in {xml_file}: {exc}")
            xml_failures += 1
            continue
        f_count = int(root.attrib.get("failures", "0"))
        e_count = int(root.attrib.get("errors", "0"))
        xml_failures += f_count + e_count
        suite_name = root.attrib.get("name", os.path.basename(xml_file))
        for tc in root.findall("testcase"):
            tc_name = tc.attrib.get("name", "unknown")
            for node_tag in ("failure", "error"):
                for node in tc.findall(node_tag):
                    msg = node.attrib.get("message", "")
                    body = node.text or ""
                    trace_sections.append(
                        f"=== {suite_name} :: {tc_name} ({node_tag}) ===\n"
                        f"Message: {msg}\n{body}\n"
                    )

    if proc.returncode != 0 or xml_failures > 0:
        raw_out = (proc.stdout or "") + "\n" + (proc.stderr or "")
        report = "\n".join(trace_sections) + "\n=== RAW GRADLE OUTPUT ===\n" + raw_out[-12000:]
        with open(os.path.join(FAIL_DIR, "testDebugUnitTest.log"), "w", encoding="utf-8") as f:
            f.write(report)
        return max(1, xml_failures), ["testDebugUnitTest.log"]

    return 0, []


os.makedirs(FAIL_DIR, exist_ok=True)

P1_PROMPT = """Phase 1 — Scoped Architecture Plan (Features 1-6)

Target Feature Specification:
__SPEC__

Instructions:
1. Inspect the relevant source files across domain, data, telecom, and UI:
   - Domain: `domain/blocking/{CallBlockingEvaluator.kt,PhoneNumberNormalizer.kt,WildcardPhoneMatcher.kt}`
   - Data: `data/db/AppDatabaseHelper.kt`, `data/{SettingsRepository.kt,BlockedNumbersRepository.kt,CallLogRepository.kt,ContactsRepository.kt,VoicemailRepository.kt}`
   - Telecom: `MyPhoneApplication.kt`, `telecom/{CallManager.kt,DialerCallController.kt,PhoneInCallService.kt,PhoneCallScreeningService.kt}`
   - UI: `ui/{MainViewModel.kt,MainPhoneScreen.kt}`, `ui/incall/InCallScreen.kt`, `ui/tabs/{RecentsScreen.kt,ContactsScreen.kt,VoicemailScreen.kt}`, `ui/dialpad/DialpadSheet.kt`, `ui/blocking/BlockedNumbersScreen.kt`, `ui/settings/SettingsScreen.kt`
   - Existing tests (check public constructors/composable signatures & viewport/pixel assertions so ZERO existing tests break): `ComposeUiScreensTest.kt`, `InCallScreenPixelRenderTest.kt`, `NonPixelCompatibilityUiTest.kt`
2. Design a clean, modular architecture preserving EVERY existing parameter default & UI invariant:
   - Every new property added to existing models (`AppSettings`, `BlockingSettings`, `IncomingCallContext`, `InCallUiState`, `ManagedCallUi`, `CallLogEntry`, `GroupedCallLogItem`, `VoicemailItem`, `PhoneContact`) and every new parameter on existing `@Composable`s MUST be appended with safe default values so all existing 88 tests compile & pass unmodified.
   - `InCallScreen`: preserve `incall_screen_root` pure white `#FFFFFF` background, `horizontal = 24.dp` outer margins (`InCallScreenPixelRenderTest` samples exterior & interior margin pixels!), `isForceDarkAllowed = false`, white `AlertDialog` containers, AND compact `360x640` vertical fit (`incall_action_mute`, `incall_action_keypad`, `incall_action_audio`, `incall_action_add_call`, `incall_action_hold`, `incall_end_call_button` must remain visible without scroll!). Keep `Note` button compact & show IVR shortcut pills row ONLY when non-empty.
   - `AppDatabaseHelper`: bump `DATABASE_VERSION = 2` using non-destructive `CREATE TABLE IF NOT EXISTS` / `CREATE INDEX IF NOT EXISTS` in `onCreate`/`onUpgrade` for new tables (`ivr_shortcuts`, `call_notes`, `speed_dials`, `preferred_sim_accounts`).
   - Implement a pure Kotlin zero-network ISO 18004 QR Code encoder (`domain/qr/QrCodeGenerator.kt`, Byte mode + Reed-Solomon ECC supporting `VCARD 3.0` contact cards; NEVER add `INTERNET` permission or external dependencies!).
   - Feature 2 MUST provide `allowRepeatCallerBreakthrough: Boolean = false` (optional toggle, default `false`) and `blockingScheduleMode: BlockingScheduleMode = BlockingScheduleMode.STRICTLY_ALL` with explicit `"Strictly All"` option (`STRICTLY_ALL`, `NIGHT_HOURS`, `WORK_HOURS`, `CUSTOM`) + injectable `currentMinuteOfDay` for deterministic testing.
   - Feature 4 (`FlipToSilenceDetector` & `CallerIdAnnouncer`): isolate sensor & `TextToSpeech` state machines cleanly in testable helpers wrapped in `runCatching` so Robolectric / headless / TTS-less OEM ROMs never fail.
3. Create `/home/dastoor/Projects/MyPhone/.workflow/change-code-plan.md` containing:
   - Scoped architecture plan and exact file change list (new files + modified files).
   - Exact file paths, exported classes/enums/functions, and full Kotlin method signatures & defaults.
   - Exact Compose `Modifier.testTag` selectors for all new dialogs, toggles, pills, badges, and buttons across Features 1-6.
   - Confirmed fast build command (`./gradlew :app:compileDebugKotlin`) and exact test command (`./gradlew testDebugUnitTest`).
   - Detailed itemized `- [ ]` acceptance checklist mapped 1:1 to every requirement in Features 1-6 + non-regression invariants.

__NO_RELEASE__
""".replace("__SPEC__", SPEC).replace("__NO_RELEASE__", NO_RELEASE_NOTE)

phase("Phase 1: Scoped Architecture Plan")
p1 = await agent(
    prompt=P1_PROMPT,
    schema=RESULT_SCHEMA,
    role="Phase 1 Architect",
    type_name="self",
    workspace="inherit",
    model=MODEL_HIGH,
)
log("Phase 1:", p1)

P2_PROMPT = """Phase 2 — Initial Implementation (Features 1-6)

Instructions:
1. Read `/home/dastoor/Projects/MyPhone/.workflow/change-code-plan.md` carefully.
2. Implement all planned production code, SQLite tables, DataStore settings, repositories, telecom integrations, and Compose UI surfaces/testTags (do NOT edit existing test files in `app/src/test` during Phase 2!).
3. Ensure every new parameter on existing data classes & `@Composable`s has safe defaults so all existing tests continue to compile.
4. Update `.workflow/change-code-plan.md` marking implemented production checklist items `[x]`.
5. Run `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin` and fix every compilation error or warning breaking tests before calling `finish`.

__NO_RELEASE__
""".replace("__NO_RELEASE__", NO_RELEASE_NOTE)

phase("Phase 2: Initial Implementation")
p2 = await agent(
    prompt=P2_PROMPT,
    schema=RESULT_SCHEMA,
    role="Phase 2 Coder",
    type_name="self",
    workspace="inherit",
    model=MODEL_CODER,
)
log("Phase 2:", p2)

P3_PROMPT = """Phase 3 — Spec-Anchored Test Suite (Features 1-6 + Non-Regression)

Target Feature Specification:
__SPEC__

Instructions:
1. Read `.workflow/change-code-plan.md` contracts and inspect the existing test suite in `app/src/test/kotlin/com/myphone/dialer/`.
2. Write comprehensive, spec-anchored tests (either in dedicated focused test files such as `SmartSeriesAndScheduleBlockingTest.kt`, `CallUtilitiesAndFeaturesRepositoryTest.kt`, `QrAndFlipAnnouncerTest.kt`, `NewFeaturesUiTest.kt` and/or clean extensions to existing UI suites) covering EVERY requirement across Features 1-6 without breaking any of the existing 88 tests:
   - Feature 1: Smart series presets for India (`+91`, `022`, `140*`/`1600*`) & international (`+1`, `+44`) numbers, custom edit, live match counts for recent logs + saved contacts warning, and saving rule from `RecentsScreen` dialog.
   - Feature 2: Repeat-Caller Breakthrough OFF (`false` default -> blocks repeat call) vs ON (`true` -> allows 2nd call within 3 minutes, still blocks emergency-unrelated? wait: emergency still always allowed; repeat after >3 min blocked again); Blocking Schedule Mode `"Strictly All"` (`STRICTLY_ALL` blocks 24/7) vs `NIGHT_HOURS` (22:00-07:00 wrap-around), `WORK_HOURS`, and `CUSTOM` window inside vs outside window + Settings & BlockedNumbers UI controls.
   - Feature 3: Saved IVR Action Pills SQLite CRUD (plus non-destructive DB v1->v2 migration preserving existing `block_rules`), ContactDetailSheet shortcut management, and `InCallScreen` one-tap IVR pill rendering (pure white / dark ink intact) triggering `onSendDtmfSequence`.
   - Feature 4: `FlipToSilenceDetector` state machine (face-up -> flat face-down fires once per ringing call; jitter/already-face-down ignored), `CallerIdAnnouncer` (`NEVER`, `HEADSET_ONLY` honoring Bluetooth/Wired vs Speaker/Earpiece, `ALWAYS`, India `en-IN` / fallback locale, silent ringer suppression, safe Robolectric no-crash), plus Settings toggles/selectors.
   - Feature 5: In-Call Scratchpad `Note` button & white `AlertDialog` on `InCallScreen`, SQLite `call_notes` persistence, inline display + edit/delete in `RecentsScreen` & `ContactDetailSheet`, and matching call notes surfaced in `MainPhoneScreen` search.
   - Feature 6: Speed-Dial `2`-`9` assignment persistence, long-press `2`-`9` dial/assign in `DialpadSheet` (preserving `1`->Voicemail & `0`->`+`); Pure Kotlin QR Code matrix verification (`VCARD 3.0` validity, version/size/finder patterns, zero network) + `"Share QR"` dialog in `ContactDetailSheet`; Voicemail `MediaPlayer` safe fallback to simulated scrubber when `audioUri` is absent/unplayable + Speaker/Earpiece toggle; Dual-SIM badge rendering on `InCallScreen`/`RecentsScreen` and preferred SIM selection per contact honored by `DialerCallController`.
   - No stress/load tests (none requested in spec).
3. Mark test checklist items `[x]` in `.workflow/change-code-plan.md`.
4. Write EVERY modified/created test file path (relative to repo root) into `.workflow/locked-tests.json` as JSON object with key `locked_tests`.
5. Run `./gradlew :app:compileDebugUnitTestKotlin` to verify clean compilation before finishing.

__NO_RELEASE__
""".replace("__SPEC__", SPEC).replace("__NO_RELEASE__", NO_RELEASE_NOTE)

phase("Phase 3: Spec-Anchored Test Suite")
p3 = await agent(
    prompt=P3_PROMPT,
    schema=RESULT_SCHEMA,
    role="Phase 3 Spec Test Author",
    type_name="self",
    workspace="inherit",
    model=MODEL_HIGH,
)
log("Phase 3:", p3)

locked_snapshot = snapshot_locked_tests()
best_checkpoint = capture_checkpoint()

attempt = 1
max_retries = 4
hard_cap = 8
best_failures: int | None = None
stall_count = 0
escalated = False

while True:
    phase(f"Phase 4: Test Execution #{attempt}")
    failing_test_count, fail_logs = run_cli_tests()
    unchecked = unchecked_plan_items()
    if failing_test_count == 0 and not fail_logs and not unchecked:
        log(f"GREEN EXIT on attempt #{attempt}: 0 failing tests and all checklist items complete.")
        break

    if failing_test_count == 0 and unchecked:
        effective_failures = len(unchecked)
        with open(os.path.join(FAIL_DIR, "checklist.log"), "w", encoding="utf-8") as cf:
            cf.write("Unchecked plan items:\n" + "\n".join(unchecked) + "\n")
        fail_logs = ["checklist.log"]
    else:
        effective_failures = failing_test_count

    log(f"Attempt #{attempt}: effective_failures={effective_failures}, fail_logs={fail_logs}")

    if best_failures is None or effective_failures < best_failures:
        if best_failures is not None and effective_failures < best_failures:
            max_retries = min(hard_cap, max(max_retries, attempt + 1))
        best_failures = effective_failures
        best_checkpoint = capture_checkpoint()
        stall_count = 0
    elif effective_failures > best_failures:
        log(f"Failures increased ({effective_failures} > {best_failures}); rolling back to best_checkpoint.")
        restore_checkpoint(best_checkpoint)
        stall_count += 1
    else:
        stall_count += 1

    if stall_count >= 2 and not escalated:
        escalated = True
        phase(f"Phase 5/6 Escalation: High-Model Direct Fix #{attempt}")
        ESC_PROMPT = """High-Model Stall Escalation Fix

Target Feature Specification:
__SPEC__

Instructions:
1. Two Coder passes stalled on __BEST_FAIL__ failures.
2. Read `.workflow/failures/*`, `.workflow/change-code-plan.md`, and implicated source files.
3. Directly fix the root cause in production code/resources (keeping `.workflow/locked-tests.json` files unmodified unless strictly fixing a clear spec contradiction), mark passing checklist items `[x]`, and run `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin`.

__NO_RELEASE__
""".replace("__SPEC__", SPEC).replace("__BEST_FAIL__", str(best_failures)).replace("__NO_RELEASE__", NO_RELEASE_NOTE)
        esc = await agent(
            prompt=ESC_PROMPT,
            schema=RESULT_SCHEMA,
            role="Escalation High Fix",
            type_name="self",
            workspace="inherit",
            model=MODEL_HIGH,
        )
        log("Escalation:", esc)
        reverted = enforce_locked_tests(locked_snapshot)
        if reverted:
            log("Reverted unauthorized edits to locked tests during escalation:", reverted)
        attempt += 1
        continue

    if attempt > max_retries or (stall_count >= 2 and escalated):
        restore_checkpoint(best_checkpoint)
        failure_excerpts = []
        for fn in fail_logs:
            fp = os.path.join(FAIL_DIR, fn)
            if os.path.isfile(fp):
                with open(fp, "r", encoding="utf-8") as ff:
                    failure_excerpts.append(f"### {fn}\n```text\n{ff.read()[-4000:]}\n```")
        blocked_md = (
            "# Workflow Blocked Report\n\n"
            f"- **Best Failure Count:** {best_failures}\n"
            f"- **Attempts:** {attempt - 1}\n"
            f"- **Escalated:** {escalated}\n\n"
            "## Remaining Failure Excerpts\n\n"
            + "\n\n".join(failure_excerpts)
            + "\n\n## Recommended Manual Resolution\nInspect failing Gradle/Robolectric logs and resolve remaining failures.\n"
        )
        with open(BLOCKED_REPORT_PATH, "w", encoding="utf-8") as bf:
            bf.write(blocked_md)
        raise RuntimeError(f"Circuit breaker stopped workflow; see {BLOCKED_REPORT_PATH}")

    phase(f"Phase 5: Failure Triage #{attempt}")
    P5_PROMPT = """Phase 5 — Failure Triage #__ATTEMPT__

Target Feature Specification:
__SPEC__

Instructions:
1. Read `.workflow/failures/*` and `.workflow/change-code-plan.md`, plus ONLY the implicated lines in failing files.
2. Update `.workflow/change-code-plan.md`: mark passing checklist items `[x]` and write/replace a concise `## Pending Fixes` section detailing exact production edits needed.
3. Do NOT edit locked test files unless an assertion unmistakably contradicts the Target Feature Specification.

__NO_RELEASE__
""".replace("__ATTEMPT__", str(attempt)).replace("__SPEC__", SPEC).replace("__NO_RELEASE__", NO_RELEASE_NOTE)
    p5 = await agent(
        prompt=P5_PROMPT,
        schema=RESULT_SCHEMA,
        role=f"Phase 5 Triage #{attempt}",
        type_name="self",
        workspace="inherit",
        model=MODEL_HIGH,
    )
    log(f"Phase 5 #{attempt}:", p5)
    locked_snapshot = snapshot_locked_tests()

    phase(f"Phase 6: Targeted Fix #{attempt}")
    P6_PROMPT = """Phase 6 — Targeted Fix #__ATTEMPT__

Instructions:
1. Read `## Pending Fixes` in `.workflow/change-code-plan.md`.
2. Implement ONLY those targeted production fixes without modifying any file listed in `.workflow/locked-tests.json`.
3. Run `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin` to verify clean compilation before finishing.

__NO_RELEASE__
""".replace("__ATTEMPT__", str(attempt)).replace("__NO_RELEASE__", NO_RELEASE_NOTE)
    p6 = await agent(
        prompt=P6_PROMPT,
        schema=RESULT_SCHEMA,
        role=f"Phase 6 Fix #{attempt}",
        type_name="self",
        workspace="inherit",
        model=MODEL_CODER,
    )
    log(f"Phase 6 #{attempt}:", p6)

    reverted = enforce_locked_tests(locked_snapshot)
    if reverted:
        log("Reverted unauthorized edits to locked tests:", reverted)

    attempt += 1
