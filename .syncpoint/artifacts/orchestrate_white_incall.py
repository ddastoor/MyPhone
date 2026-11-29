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

SPEC = """the call screen (both incoming and outgoing) background is still black .. 
fix this by making the background white...

Attached screenshots from the user's device (inspect in Phase 1):
- /home/dastoor/.gemini/antigravity/brain/37466b5c-caa6-46eb-a35c-530f050b55ef/.user_uploaded/media_1795956950633_6b236c7b.png
- /home/dastoor/.gemini/antigravity/brain/37466b5c-caa6-46eb-a35c-530f050b55ef/.user_uploaded/media_1795957037930_361bc56b.png

Root-cause note from device screenshots:
- Both screenshots show dark system status bar icons (6:25 / 6:26 in black, proving SystemBarStyle.light ran) while the Compose surface underneath was inverted to dark navy (#101926) by Android GPU RenderThread Force-Dark because Theme.Phone inherits Theme.Material.Light.NoActionBar without `android:forceDarkAllowed=false`, and InCallActivity still passed user's Dark ThemeMode to MyPhoneTheme.
- Fix both: use a crisp pure white (#FFFFFF) call screen surface across ALL incoming & outgoing states AND disable Force-Dark / dark-mode leakage at manifest/XML theme (`Theme.Phone.InCall` with `android:forceDarkAllowed=false` and `@android:color/white` windowBackground), `InCallActivity` (`window.decorView.isForceDarkAllowed = false`, `ColorDrawable(WHITE)`, `ThemeMode.LIGHT`), and `InCallScreen` (`LocalView.current.isForceDarkAllowed = false` in `SideEffect`, solid `#FFFFFF` background)."""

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
    "IMPORTANT: Do NOT modify version.properties, do NOT run ./scripts/publish-release.sh, "
    "and do NOT run git commit, git push, git tag, or gh release create during this workflow phase "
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

phase("Phase 1: Scoped Architecture Plan")
p1 = await agent(
    prompt=f"""Phase 1 — Scoped Architecture Plan

Target Feature Specification:
{SPEC}

Instructions:
1. Read the two attached device screenshots (`media_1795956950633_6b236c7b.png`, `media_1795957037930_361bc56b.png`) AND inspect ONLY directly relevant call screen & theme files:
   - `app/src/main/res/values/themes.xml`
   - `app/src/main/AndroidManifest.xml`
   - `app/src/main/kotlin/com/myphone/dialer/ui/theme/Color.kt`
   - `app/src/main/kotlin/com/myphone/dialer/ui/incall/InCallActivity.kt`
   - `app/src/main/kotlin/com/myphone/dialer/ui/incall/InCallScreen.kt`
   - Existing `InCallScreen` test files (`InCallScreenPixelRenderTest.kt`, `ComposeUiScreensTest.kt`, `NonPixelCompatibilityUiTest.kt`)
2. Design a complete, airtight fix that makes BOTH incoming and outgoing call screens (plus active, holding, IVR keypad, and call-ended states) render with a true pure white `#FFFFFF` background AND guarantees Android/OEM Force-Dark cannot invert it back to black/dark navy:
   - Pure white background (`Color(0xFFFFFFFF)` / `Color.White`) on `InCallBackgroundTop`, `InCallBackgroundMiddle`, `InCallBackgroundBottom`, and crisp light neutral containers on `InCallScreen` (buttons, keypad keys, held banner, swipe bar) with dark readable foregrounds.
   - `app/src/main/res/values/themes.xml`: Add `<item name="android:forceDarkAllowed">false</item>` to `Theme.Phone` and define `Theme.Phone.InCall` with `android:forceDarkAllowed=false` and `android:windowBackground=@android:color/white`.
   - `app/src/main/AndroidManifest.xml`: Apply `android:theme="@style/Theme.Phone.InCall"` on `.ui.incall.InCallActivity`.
   - `InCallActivity.kt`: Set `window.decorView.isForceDarkAllowed = false` (API 29+) and `window.setBackgroundDrawable(ColorDrawable(AndroidColor.WHITE))`, keep `SystemBarStyle.light`, and wrap `InCallScreen` in `MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false)` so call screen dialogs (`QuickReplies`, `AudioRoutes`, `SIM Chooser`, `PostDialWait`) are never dark-themed even when phone dark mode is enabled.
   - `InCallScreen.kt`: Call `val hostView = LocalView.current` and `SideEffect` setting `if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) hostView.isForceDarkAllowed = false`, and ensure `incall_screen_root` uses pure white `Color(0xFFFFFFFF)` background (`InCallBackgroundTop`/`Middle`/`Bottom`).
3. Write `/home/dastoor/Projects/MyPhone/.workflow/change-code-plan.md` with:
   - Scoped architecture plan & minimal file change list.
   - Exact file paths, exported constants/theme symbols, and signatures.
   - Exact Compose `Modifier.testTag` selectors (`incall_screen_root`, `incall_swipe_bar`, etc.).
   - Exact build (`./gradlew :app:compileDebugKotlin`) and test (`./gradlew testDebugUnitTest`) commands.
   - Itemized `- [ ]` acceptance checklist covering every requirement (white `#FFFFFF` rendering AND Force-Dark immunity at manifest/theme, Activity `decorView`, and Compose `LocalView`).

{NO_RELEASE_NOTE}
""",
    schema=RESULT_SCHEMA,
    role="Phase 1 Architect",
    type_name="self",
    workspace="inherit",
    model=MODEL_HIGH,
)
log("Phase 1:", p1)

phase("Phase 2: Initial Implementation")
p2 = await agent(
    prompt=f"""Phase 2 — Initial Implementation

Instructions:
1. Read `.workflow/change-code-plan.md`.
2. Implement ONLY the planned production code, manifest, and `themes.xml` edits listed in `.workflow/change-code-plan.md` (do NOT edit test files in Phase 2).
3. Update `.workflow/change-code-plan.md` to mark implemented code checklist items `[x]`.
4. Run `./gradlew :app:compileDebugKotlin` and fix any compilation/resource errors before finishing.

{NO_RELEASE_NOTE}
""",
    schema=RESULT_SCHEMA,
    role="Phase 2 Coder",
    type_name="self",
    workspace="inherit",
    model=MODEL_CODER,
)
log("Phase 2:", p2)

phase("Phase 3: Spec-Anchored Test Suite")
p3 = await agent(
    prompt=f"""Phase 3 — Spec-Anchored Test Suite

Target Feature Specification:
{SPEC}

Instructions:
1. Read `.workflow/change-code-plan.md` contracts and inspect the existing `InCallScreen` test suites (`InCallScreenPixelRenderTest.kt`, `ComposeUiScreensTest.kt`, `NonPixelCompatibilityUiTest.kt`).
2. Update and expand tests anchored STRICTLY to the user's specification ("the call screen (both incoming and outgoing) background is still black .. fix this by making the background white..."):
   - In `InCallScreenPixelRenderTest.kt` (and/or UI tests): assert rendered pixels of `incall_screen_root` are **pure white `#FFFFFF`** (e.g., luminance >= 0.98f, R/G/B >= 0.99f) for BOTH incoming (`STATE_RINGING`, `STATE_SIMULATED_RINGING`) AND outgoing (`STATE_DIALING`, `STATE_CONNECTING`, `STATE_SELECT_PHONE_ACCOUNT`) plus `STATE_ACTIVE`, `STATE_HOLDING`, IVR keypad, and ended states, AND assert `LocalView.current.isForceDarkAllowed == false`.
   - Assert `InCallActivity` launches with `Theme.Phone.InCall`, `window.decorView.isForceDarkAllowed == false`, white window background drawable/theme attribute, light system bars, `android:forceDarkAllowed == false` in the resolved theme, and light dialog backgrounds even if `settings.themeMode == ThemeMode.DARK`.
3. Mark test checklist items `[x]` in `.workflow/change-code-plan.md`.
4. Write EVERY modified/created test file path (relative to repo root) into `.workflow/locked-tests.json` (`{{"locked_tests": [...]}}`).
5. Run `./gradlew :app:compileDebugUnitTestKotlin` to verify clean test compilation.

{NO_RELEASE_NOTE}
""",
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
        esc = await agent(
            prompt=f"""High-Model Stall Escalation Fix

Target Feature Specification:
{SPEC}

Instructions:
1. Two Coder passes stalled on {best_failures} failures.
2. Read `.workflow/failures/*`, `.workflow/change-code-plan.md`, and implicated source files.
3. Directly fix the root cause in production code (keeping `.workflow/locked-tests.json` files unmodified unless strictly fixing a clear spec contradiction), mark passing checklist items `[x]`, and run `./gradlew :app:compileDebugKotlin`.

{NO_RELEASE_NOTE}
""",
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
            + "\n\n## Recommended Manual Resolution\nInspect failing Robolectric/Gradle logs and fix white/Force-Dark config.\n"
        )
        with open(BLOCKED_REPORT_PATH, "w", encoding="utf-8") as bf:
            bf.write(blocked_md)
        raise RuntimeError(f"Circuit breaker stopped workflow; see {BLOCKED_REPORT_PATH}")

    phase(f"Phase 5: Failure Triage #{attempt}")
    p5 = await agent(
        prompt=f"""Phase 5 — Failure Triage #{attempt}

Target Feature Specification:
{SPEC}

Instructions:
1. Read `.workflow/failures/*` and `.workflow/change-code-plan.md`, plus ONLY the implicated lines in failing files.
2. Update `.workflow/change-code-plan.md`: mark passing checklist items `[x]` and write/replace a concise `## Pending Fixes` section detailing exact production code edits needed.
3. Do NOT edit locked test files unless an assertion unmistakably contradicts the Target Feature Specification.

{NO_RELEASE_NOTE}
""",
        schema=RESULT_SCHEMA,
        role=f"Phase 5 Triage #{attempt}",
        type_name="self",
        workspace="inherit",
        model=MODEL_HIGH,
    )
    log(f"Phase 5 #{attempt}:", p5)
    locked_snapshot = snapshot_locked_tests()

    phase(f"Phase 6: Targeted Fix #{attempt}")
    p6 = await agent(
        prompt=f"""Phase 6 — Targeted Fix #{attempt}

Instructions:
1. Read `## Pending Fixes` in `.workflow/change-code-plan.md`.
2. Implement ONLY those targeted production fixes without modifying any file listed in `.workflow/locked-tests.json`.
3. Run `./gradlew :app:compileDebugKotlin` to verify clean compilation before finishing.

{NO_RELEASE_NOTE}
""",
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
