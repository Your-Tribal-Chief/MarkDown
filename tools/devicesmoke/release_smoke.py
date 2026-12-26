#!/usr/bin/env python3
"""Drives the R8-minified release APK on an emulator with adb + uiautomator.

The instrumented tests run against the debug build; this checks the build users actually install,
where code shrinking could break things reached only through reflection or from JavaScript (the
WebView bridges). Fails on any crash of the app.

Usage: release_smoke.py <release.apk> <screenshot dir>
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "dev.markforge.app"
APK, SHOTS = sys.argv[1], sys.argv[2]
os.makedirs(SHOTS, exist_ok=True)


def adb(*args, check=True, text=True):
    r = subprocess.run(["adb", *args], capture_output=True, text=text)
    if check and r.returncode != 0:
        raise SystemExit(f"adb {' '.join(args)} failed: {r.stderr or r.stdout}")
    return r.stdout


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
    try:
        root = ET.fromstring(xml[xml.index("<?xml"):] if "<?xml" in xml else xml)
    except Exception:
        return []
    out = []
    for n in root.iter("node"):
        b = re.findall(r"\d+", n.get("bounds", "0,0,0,0"))
        out.append({
            "text": n.get("text", ""), "desc": n.get("content-desc", ""),
            "enabled": n.get("enabled") == "true", "clickable": n.get("clickable") == "true",
            "center": ((int(b[0]) + int(b[2])) // 2, (int(b[1]) + int(b[3])) // 2) if len(b) == 4 else (0, 0),
        })
    return out


def find(label, exact=True, enabled=None):
    for n in nodes():
        for value in (n["text"], n["desc"]):
            if (value == label if exact else label in value) and (enabled is None or n["enabled"] == enabled):
                return n
    return None


def crashed():
    log = adb("logcat", "-d", "-b", "crash", check=False)
    return f"Process: {PKG}," in log and log


def wait_for(label, timeout, exact=True, enabled=None):
    end = time.time() + timeout
    while time.time() < end:
        c = crashed()
        if c:
            raise SystemExit("App crashed:\n" + c[-4000:])
        n = find(label, exact, enabled)
        if n:
            return n
        time.sleep(2)
    shot("timeout_" + re.sub(r"\W+", "_", label))
    seen = sorted({x["text"] or x["desc"] for x in nodes() if x["text"] or x["desc"]})
    engine = adb("logcat", "-d", "-s", "MarkForgeTex:I", check=False).strip().splitlines()[-60:]
    raise SystemExit(f"Timed out waiting for '{label}'. On screen: {seen[:40]}\nTeX engine log:\n" + "\n".join(engine))


def tap(label, timeout=30, exact=True, enabled=None):
    n = wait_for(label, timeout, exact, enabled)
    adb("shell", "input", "tap", str(n["center"][0]), str(n["center"][1]))
    time.sleep(1.5)


def shot(name):
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout
    open(os.path.join(SHOTS, f"release_{name}.png"), "wb").write(png)


def step(msg):
    print(f"[release-smoke] {msg}", flush=True)


adb("uninstall", PKG, check=False)
adb("install", "-r", APK)
adb("logcat", "-c")
adb("logcat", "-b", "crash", "-c", check=False)

step("launch")
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
wait_for("Library", 60)
shot("01_library")

step("LaTeX: new project from template, compile")
tap("LaTeX")
tap("New project")
tap("Create")
wait_for("Compile", 300, enabled=True)
tap("Compile", enabled=True)
wait_for("PDF ready", 300, exact=False)
shot("02_latex_compiled")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
time.sleep(1)

step("LaTeX: import a report as .zip, download its packages from TeX Live, compile")
import shutil
import tempfile
here = os.path.dirname(os.path.abspath(__file__))
zip_path = shutil.make_archive(os.path.join(tempfile.mkdtemp(), "capstone-report"), "zip", here, "capstone-report")
adb("push", zip_path, "/sdcard/Download/capstone-report.zip")
adb("shell", "content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary", check=False)
tap("Import .zip", 30)
time.sleep(4)
if not find("capstone-report.zip"):
    # The system picker opened on "Recent": go to Downloads.
    shot("02b_picker")
    tap("Show roots", 20)
    tap("Downloads", 20)
tap("capstone-report.zip", 30)
wait_for("Compile", 300, enabled=True)
started = time.time()
tap("Compile", enabled=True)
wait_for("PDF ready", 1200, exact=False)
print(f"[release-smoke] capstone report: PDF after {time.time() - started:.0f} s", flush=True)
engine = adb("logcat", "-d", "-s", "MarkForgeTex:I", check=False)
print("\n".join(l for l in engine.splitlines() if re.search(r"pass \d|bibtex|PDF made|renderer gone|failed", l)), flush=True)
time.sleep(6)
shot("02c_capstone_pdf")
if not find("1 error in the document", exact=False):
    shot("02d_capstone_messages")
    raise SystemExit("Expected only the missing signature image as an error")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
time.sleep(1)

step("Quick Paste via share intent, preview with math")
text = "Release check. Whitney: \\kappa(G) \\le \\delta(G)"
adb("shell", f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{text}' -n {PKG}/.MainActivity")
tap("Preview", 30)
time.sleep(8)
shot("03_reader")
log = adb("logcat", "-d", "-s", "MarkForgeReader:I")
if "rendered via" not in log:
    raise SystemExit("The reader never reported a render. Log:\n" + log[-2000:])

step("Settings")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
time.sleep(1)
tap("Settings", 20)
shot("04_settings")

c = crashed()
if c:
    raise SystemExit("App crashed:\n" + c[-4000:])
step("PASS: release build launched, compiled LaTeX to PDF, rendered Markdown, no crashes")
