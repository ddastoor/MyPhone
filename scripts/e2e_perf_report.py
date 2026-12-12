#!/usr/bin/env python3
"""Summarise performance signals captured during the emulator E2E run.

usage: e2e_perf_report.py <strictmode_logcat.txt> <gfxinfo.txt>
Prints StrictMode violations (main-thread disk/network, leaks) grouped by MyPhone code location,
and the frame-time statistics from `dumpsys gfxinfo`. Informational: never fails the run.
"""
import re
import sys
from collections import Counter


def strictmode(path):
    try:
        lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
    except OSError:
        print("    (no StrictMode capture)")
        return
    kinds = Counter()
    places = Counter()
    current = None
    for line in lines:
        m = re.search(r"StrictMode policy violation[^:]*: android\.os\.strictmode\.(\w+)", line)
        if m:
            current = m.group(1)
            kinds[current] += 1
            continue
        if current:
            at = re.search(r"at (com\.myphone\.dialer\.[\w.$]+)\(([^)]*)\)", line)
            if at:
                places[(current, at.group(1), at.group(2))] += 1
                current = None
    total = sum(kinds.values())
    print(f"    StrictMode violations: {total}")
    for kind, n in kinds.most_common():
        print(f"      {n:5d}  {kind}")
    if places:
        print("    Top MyPhone locations:")
        for (kind, method, where), n in places.most_common(15):
            print(f"      {n:5d}  {kind:28s} {method} ({where})")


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
    strictmode(sys.argv[1])
    gfx(sys.argv[2])
