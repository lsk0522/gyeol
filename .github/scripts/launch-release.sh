#!/usr/bin/env bash
# Installs the APK people actually get and checks that it opens and stays open.
set -euo pipefail
app=io.github.lsk0522.gyeol

adb uninstall "$app" >/dev/null 2>&1 || true
adb install app/build/outputs/apk/release/app-release.apk
adb logcat -c
adb shell am start -W -n "$app/.MainActivity"
sleep 5
mkdir -p app/build/outputs/device
adb exec-out screencap -p > app/build/outputs/device/screen.png
if ! adb shell ps -A 2>/dev/null | grep -q "$app" && ! adb shell ps | grep -q "$app"; then
  adb logcat -d -b crash,main | tail -100
  echo "The app is not running after launch" >&2
  exit 1
fi
