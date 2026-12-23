#!/usr/bin/env python3
"""Corrects a photo in the APK people actually get, with nothing but touches.

The tests run on another build. Shrinking the code can break what is only used from native code, and only this shows it.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "io.github.lsk0522.gyeol"
PHOTO = "/sdcard/Pictures/gyeol-release.png"


def adb(*command):
    return subprocess.run(["adb", "shell", *command], capture_output=True, text=True, timeout=60).stdout


def nodes():
    adb("rm", "-f", "/sdcard/ui.xml")
    adb("uiautomator", "dump", "/sdcard/ui.xml")
    text = adb("cat", "/sdcard/ui.xml")
    try:
        return [(n.get("text") or n.get("content-desc") or "", n) for n in ET.fromstring(text).iter("node")]
    except ET.ParseError:
        return []


def wait_for(pattern, seconds=60, tap=False):
    end = time.time() + seconds
    seen = []
    while time.time() < end:
        found = nodes()
        seen = [name for name, _ in found if name]
        for name, node in found:
            if re.fullmatch(pattern, name):
                print(f"Found {name!r}")
                if tap:
                    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                    adb("input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                return
        time.sleep(1)
    print(subprocess.run(["adb", "logcat", "-d", "-t", "150"], capture_output=True, text=True).stdout)
    sys.exit(f"{pattern!r} did not appear. On screen: {seen}")


for name in ["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "ACCESS_MEDIA_LOCATION"]:
    adb("pm", "grant", APP, f"android.permission.{name}")
adb("mkdir", "-p", "/sdcard/Pictures")
adb("screencap", "-p", PHOTO)
adb("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file://{PHOTO}")
adb("am", "force-stop", APP)
adb("am", "start", "-W", "-n", f"{APP}/.MainActivity")
wait_for("Maybe later|Not now|Later", tap=True)
wait_for("Photo, .*", tap=True)
wait_for("Auto", tap=True)
wait_for("Compare with the original")
time.sleep(3)
broken = adb("logcat", "-d", "-s", "Gyeol:W")
if "do not work here" in broken or "Could not draw" in broken:
    sys.exit(broken)
wait_for("Save this", tap=True)
wait_for("Undo saving")
subprocess.run("adb exec-out screencap -p > app/build/outputs/device/corrected.png", shell=True)
print("The release build corrects and saves a photo")
