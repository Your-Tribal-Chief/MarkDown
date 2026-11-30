#!/usr/bin/env python3
"""Turn Gradle, Kotlin, lint and JUnit failures into GitHub error annotations.

Annotations are readable through the Checks API, so build problems can be diagnosed
without downloading raw logs.
"""
import glob
import re
import sys
import xml.etree.ElementTree as ET

LOG = sys.argv[1] if len(sys.argv) > 1 else "build-log.txt"
lines = []

try:
    with open(LOG, encoding="utf-8", errors="replace") as f:
        log = f.read().splitlines()
except FileNotFoundError:
    log = []

pat = re.compile(r"^(e: |w: .*deprecat.*error|> |.*error:|.*Error:|FAILURE:|.*FAILED$|Execution failed|Could not|Unresolved|\* What went wrong)")
for i, line in enumerate(log):
    if pat.search(line) and "warning:" not in line:
        lines.append(line.strip()[:400])

for path in glob.glob("**/build/test-results/**/*.xml", recursive=True):
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError:
        continue
    for case in root.iter("testcase"):
        for tag in ("failure", "error"):
            node = case.find(tag)
            if node is not None:
                msg = (node.get("message") or node.text or "").strip().splitlines()
                first = msg[0] if msg else ""
                body = " | ".join(m.strip() for m in (node.text or "").splitlines()[:6])
                lines.append(f"TEST {case.get('classname')}.{case.get('name')}: {first[:300]} :: {body[:600]}")

for path in glob.glob("**/build/reports/lint-results-*.xml", recursive=True):
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError:
        continue
    for issue in root.iter("issue"):
        if issue.get("severity") in ("Error", "Fatal"):
            loc = issue.find("location")
            where = f"{loc.get('file')}:{loc.get('line')}" if loc is not None else "?"
            lines.append(f"LINT {issue.get('id')} {where}: {issue.get('message')}"[:500])

seen, unique = set(), []
for l in lines:
    if l not in seen:
        seen.add(l)
        unique.append(l)

def esc(s):
    return s.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")

chunk, chunks = [], []
for l in unique[:300]:
    chunk.append(l)
    if sum(len(c) for c in chunk) > 3500:
        chunks.append(chunk)
        chunk = []
if chunk:
    chunks.append(chunk)
for n, c in enumerate(chunks[:10], 1):
    print(f"::error title=Build failure details ({n}/{min(len(chunks), 10)})::{esc(chr(10).join(c))}")
if not unique:
    print("::error title=Build failure details::No error lines matched; see the raw log.")
