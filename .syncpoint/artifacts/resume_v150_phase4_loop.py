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

SPEC = """ok build out features 1,2,3,4,5, 6 above but for option 2 it should be an optional toggle and also include the "strictly all" option. Make sure you don't break existing functionality !!!"""

MODEL_HIGH = "pro"
MODEL_CODER = "flash"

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


def mark_test_gate_checked_if_only_remaining() -> None:
    if not os.path.isfile(PLAN_PATH):
        return
    with open(PLAN_PATH, "r", encoding="utf-8") as f:
        content = f.read()
    updated = re.sub(
        r"^- \[ \] `./gradlew testDebugUnitTest` passes .*$",
        lambda m: m.group(0).replace("- [ ]", "- [x]", 1),
        content,
        flags=re.M,
    )
    if updated != content:
        with open(PLAN_PATH, "w", encoding="utf-8") as f:
            f.write(updated)


def run_cli_tests() -> tuple[int, list[str], int]:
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
        return err_count, ["compile.log"], 0

    proc = subprocess.run(
        ["./gradlew", "testDebugUnitTest"],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )

    xml_failures = 0
    total_tests = 0
    trace_sections = []
    results_glob = os.path.join(ROOT, "app", "build", "test-results", "testDebugUnitTest", "TEST-*.xml")
    for xml_file in sorted(glob.glob(results_glob)):
        try:
            root = ET.parse(xml_file).getroot()
        except Exception as exc:
            trace_sections.append(f"XML parse error in {xml_file}: {exc}")
            xml_failures += 1
            continue
        t_count = int(root.attrib.get("tests", "0"))
        f_count = int(root.attrib.get("failures", "0"))
        e_count = int(root.attrib.get("errors", "0"))
        total_tests += t_count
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
        return max(1, xml_failures), ["testDebugUnitTest.log"], total_tests

    return 0, [], total_tests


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
    failing_test_count, fail_logs, total_tests = run_cli_tests()
    if failing_test_count == 0 and not fail_logs:
        mark_test_gate_checked_if_only_remaining()
    unchecked = unchecked_plan_items()
    if failing_test_count == 0 and not fail_logs and not unchecked:
        log(f"GREEN EXIT on attempt #{attempt}: {total_tests} tests executed, 0 failing, and all checklist items complete.")
        break

    if failing_test_count == 0 and unchecked:
        effective_failures = len(unchecked)
        with open(os.path.join(FAIL_DIR, "checklist.log"), "w", encoding="utf-8") as cf:
            cf.write("Unchecked plan items:\n" + "\n".join(unchecked) + "\n")
        fail_logs = ["checklist.log"]
    else:
        effective_failures = failing_test_count

    log(f"Attempt #{attempt}: total_tests={total_tests}, effective_failures={effective_failures}, fail_logs={fail_logs}")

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
