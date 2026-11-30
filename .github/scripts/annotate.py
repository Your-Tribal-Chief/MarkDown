#!/usr/bin/env python3
"""Turn Gradle output and test reports into GitHub annotations.

Annotations are readable through the GitHub API, so build failures can be
diagnosed without downloading raw logs.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET


def esc(s: str) -> str:
    return s.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def test_summary() -> None:
    per_module = {}
    failures = []
    for path in glob.glob("**/build/test-results/**/*.xml", recursive=True):
        module = path.split("/build/")[0]
        variant = path.split("/test-results/")[1].split("/")[0]
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            continue
        key = f"{module} ({variant})"
        t, f = per_module.get(key, (0, 0))
        t += int(root.get("tests", 0))
        f += int(root.get("failures", 0)) + int(root.get("errors", 0))
        per_module[key] = (t, f)
        for case in root.iter("testcase"):
            for bad in list(case.findall("failure")) + list(case.findall("error")):
                msg = (bad.get("message") or bad.text or "").strip().splitlines()[:6]
                failures.append(f"{case.get('classname')}.{case.get('name')}: " + " | ".join(msg))
    if per_module:
        lines = [f"{k}: {t} tests, {f} failed" for k, (t, f) in sorted(per_module.items())]
        print(f"::notice title=Unit tests::{esc(chr(10).join(lines))}")
    for i, fl in enumerate(failures[:8]):
        print(f"::error title=Test failure {i + 1}::{esc(fl[:3000])}")


def log_errors(log_path: str) -> None:
    if not os.path.exists(log_path):
        return
    lines = open(log_path, encoding="utf-8", errors="replace").read().splitlines()
    keep, i = [], 0
    pattern = re.compile(r"^e: |error:|Error:| FAILED|What went wrong|Could not |Cannot |Unresolved|> Task .*FAILED|Execution failed|Caused by")
    while i < len(lines):
        if pattern.search(lines[i]):
            keep.extend(lines[i:i + 4])
            i += 4
        else:
            i += 1
    if not keep:
        keep = lines[-80:]
    text = "\n".join(dict.fromkeys(keep))  # de-duplicate, keep order
    chunks = [text[j:j + 6000] for j in range(0, min(len(text), 48000), 6000)]
    for n, c in enumerate(chunks, 1):
        print(f"::error title=Build log {n}/{len(chunks)}::{esc(c)}")


if __name__ == "__main__":
    mode = sys.argv[1]
    if mode == "tests":
        test_summary()
    elif mode == "log":
        log_errors(sys.argv[2])
