#!/usr/bin/env python3
"""Turn Gradle, Kotlin, lint and JUnit failures into GitHub error annotations.

Annotations are readable through the Checks API, so build problems can be diagnosed
without downloading raw logs. Only real error lines are kept (no task-progress noise).
"""
import glob
import re
import sys
import xml.etree.ElementTree as ET

LOG = sys.argv[1] if len(sys.argv) > 1 else "build-log.txt"
try:
    with open(LOG, encoding="utf-8", errors="replace") as f:
        log = f.read().splitlines()
except FileNotFoundError:
    log = []

out = []

# 1. Failed tests (most specific signal).
for path in sorted(glob.glob("**/build/test-results/**/*.xml", recursive=True)):
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError:
        continue
    for case in root.iter("testcase"):
        for tag in ("failure", "error"):
            node = case.find(tag)
            if node is None:
                continue
            text = (node.text or node.get("message") or "").strip().splitlines()
            head = [t.strip() for t in text if t.strip()][:8]
            out.append(f"TEST {case.get('classname')}.{case.get('name')}\n  " + "\n  ".join(head))

# 2. Kotlin / Java / AAPT / KSP compiler errors.
err = re.compile(r"^(e: |error: |.*\.(kt|java|xml):\d+: error|ERROR:|AAPT: error)")
for line in log:
    if err.search(line.strip()):
        out.append(line.strip()[:500])

# 3. Gradle's "What went wrong" blocks.
for i, line in enumerate(log):
    if line.strip().startswith("* What went wrong"):
        block = []
        for nxt in log[i + 1:i + 25]:
            if nxt.strip().startswith("* Try") or nxt.strip().startswith("* Exception is"):
                break
            if nxt.strip():
                block.append(nxt.rstrip()[:300])
        out.append("GRADLE\n" + "\n".join(block))

# 4. Lint errors.
for path in sorted(glob.glob("**/build/reports/lint-results-*.xml", recursive=True)):
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError:
        continue
    for issue in root.iter("issue"):
        if issue.get("severity") in ("Error", "Fatal"):
            loc = issue.find("location")
            where = f"{loc.get('file')}:{loc.get('line')}" if loc is not None else "?"
            out.append(f"LINT {issue.get('id')} {where}: {issue.get('message')}"[:600])

seen, unique = set(), []
for item in out:
    if item not in seen:
        seen.add(item)
        unique.append(item)


def esc(s):
    return s.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


chunks, cur, size = [], [], 0
for item in unique:
    if size + len(item) > 3800 and cur:
        chunks.append(cur)
        cur, size = [], 0
    cur.append(item)
    size += len(item)
if cur:
    chunks.append(cur)
chunks = chunks[:9]
for n, c in enumerate(chunks, 1):
    print(f"::error title=Failure details {n}/{len(chunks)}::{esc(chr(10).join(c))}")
if not unique:
    tail = "\n".join(l for l in log[-60:] if not l.startswith("> Task"))
    print(f"::error title=Failure details (log tail)::{esc(tail[-3800:])}")
