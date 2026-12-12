#!/usr/bin/env python3
"""Summarise performance signals captured during the emulator E2E run.

usage: e2e_perf_report.py <strictmode_logcat.txt> <gfxinfo.txt> [r8_mapping.txt]
Prints StrictMode violations (main-thread disk/network, leaks) grouped by MyPhone code location,
and the frame-time statistics from `dumpsys gfxinfo`. With the R8 mapping of the installed build,
locations are shown with their source names (Class.method:line) instead of the shrunk ones, and each
location also lists the MyPhone code that called it. Informational: never fails the run.
"""
import re
import sys
from collections import Counter, defaultdict

FRAME = re.compile(r"at (com\.myphone\.dialer\.[\w.$]+)\.([\w$<>]+)\(([^)]*)\)")
MAPPED_LINE = re.compile(r"^\s+(?:(\d+):(\d+):)?([^\s]+) ([^\s(]+)\(([^)]*)\)(?::(\d+)(?::(\d+))?)? -> (\S+)$")
CLASS_LINE = re.compile(r"^(\S+) -> (\S+):$")


class Retracer:
    """Maps shrunk frames back to source names with an R8 mapping file (classes, methods, inlining)."""

    def __init__(self, path):
        self.classes = {}
        self.methods = defaultdict(list)  # (obf class, obf method) -> [(start, end, [(class, method, line0, start0)])]
        self.map_id = None
        if not path:
            return
        try:
            lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
        except OSError:
            return
        current = None
        current_orig = None
        last_key = None
        for line in lines:
            if line.startswith("# pg_map_id:"):
                self.map_id = line.split()[-1]
                continue
            m = CLASS_LINE.match(line)
            if m:
                current_orig, current = m.group(1), m.group(2)
                self.classes[current] = current_orig
                continue
            if current is None or not line.startswith("    "):
                continue
            m = MAPPED_LINE.match(line)
            if not m or m.group(1) is None:
                continue
            start, end = int(m.group(1)), int(m.group(2))
            name = m.group(4)
            orig_class, orig_method = (name.rsplit(".", 1) if "." in name else (current_orig, name))
            orig_start = int(m.group(6)) if m.group(6) else 0
            orig_end = int(m.group(7)) if m.group(7) else orig_start
            key = (current, m.group(8), start, end)
            entry = (orig_class, orig_method, orig_start, orig_end, start)
            if key == last_key:
                self.methods[(current, m.group(8))][-1][2].append(entry)
            else:
                self.methods[(current, m.group(8))].append((start, end, [entry]))
            last_key = key

    def frame(self, cls, method, where):
        """Source name of one stack frame, innermost inlined call first; unchanged when unknown."""
        line_match = re.search(r":(\d+)$", where)
        line = int(line_match.group(1)) if line_match else None
        orig_class = self.classes.get(cls)
        if orig_class is None:
            return f"{cls}.{method}({where})"
        for start, end, chain in self.methods.get((cls, method), []):
            if line is None or start <= line <= end:
                parts = []
                for c, m, o_start, o_end, mapped_start in chain:
                    src_line = o_start + (line - mapped_start) if (line is not None and o_end != o_start) else o_start
                    parts.append(f"{short(c)}.{m}:{src_line}")
                # The last entry is the method on the real call stack; earlier ones were inlined into it.
                outer = parts[-1]
                return outer if len(parts) == 1 else f"{outer} (inlined {' < '.join(parts[:-1])})"
        return f"{short(orig_class)}.{method}({where})"


def short(name):
    return name.replace("com.myphone.dialer.", "")


def strictmode(path, retracer):
    try:
        lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
    except OSError:
        print("    (no StrictMode capture)")
        return
    kinds = Counter()
    places = Counter()
    callers = defaultdict(Counter)
    current = None
    frames = []

    def flush():
        if current and frames:
            top = retracer.frame(*frames[0])
            places[(current, top)] += 1
            if len(frames) > 1:
                callers[(current, top)][retracer.frame(*frames[1])] += 1

    for line in lines:
        m = re.search(r"StrictMode policy violation[^:]*: android\.os\.strictmode\.(\w+)", line)
        if m:
            flush()
            current = m.group(1)
            frames = []
            kinds[current] += 1
            continue
        if current and len(frames) < 2:
            at = FRAME.search(line)
            if at:
                frames.append(at.groups())
    flush()
    total = sum(kinds.values())
    print(f"    StrictMode violations: {total}")
    for kind, n in kinds.most_common():
        print(f"      {n:5d}  {kind}")
    if places:
        note = "" if retracer.classes else " (shrunk names: no R8 mapping given)"
        print(f"    Top MyPhone locations{note}:")
        for (kind, where), n in places.most_common(20):
            print(f"      {n:5d}  {kind:26s} {where}")
            for caller, c in callers[(kind, where)].most_common(3):
                print(f"               {c:5d}  called from {caller}")
        # Leaks (cursors, streams never closed) are few but each one is a real bug: list them all.
        leaks = [(where, n) for (kind, where), n in places.items() if kind == "LeakedClosableViolation"]
        if leaks:
            print("    Resources never closed (opened at):")
            for where, n in sorted(leaks, key=lambda x: -x[1]):
                print(f"      {n:5d}  {where}")
                for caller, c in callers[("LeakedClosableViolation", where)].most_common(2):
                    print(f"               {c:5d}  called from {caller}")


def gfx(path):
    try:
        text = open(path, encoding="utf-8", errors="replace").read()
    except OSError:
        print("    (no gfxinfo capture)")
        return
    wanted = ("Total frames rendered", "Janky frames", "50th percentile", "90th percentile",
              "95th percentile", "99th percentile", "Number Slow UI thread", "Number Slow bitmap uploads",
              "Number Slow issue draw commands", "Number Frame deadline missed")
    seen = set()
    for line in text.splitlines():
        line = line.strip()
        for key in wanted:
            if line.startswith(key) and key not in seen:
                seen.add(key)
                print("    " + line)


if __name__ == "__main__":
    print("==> Performance report")
    strictmode(sys.argv[1], Retracer(sys.argv[3] if len(sys.argv) > 3 else None))
    gfx(sys.argv[2])
