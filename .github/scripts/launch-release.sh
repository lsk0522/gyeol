#!/usr/bin/env bash
# Installs the APK people actually get and checks that it opens and stays open.
set -euo pipefail
app=io.github.lsk0522.gyeol

adb uninstall "$app" >/dev/null 2>&1 || true
# On the old Android, sending a large file sometimes never ends. Then the connection has to start over.
for try in 1 2 3 4 5 6 7 8; do
  timeout 90 adb install --no-streaming app/build/outputs/apk/release/app-release.apk && break
  [ $try = 8 ] && exit 1
  adb reconnect
  adb wait-for-device
done
# Android refuses to empty its log while anything is still reading it.
for wait in 1 2 4 0; do adb logcat -c && break; [ $wait = 0 ] && exit 1; sleep $wait; done
adb shell am start -W -n "$app/.MainActivity"
sleep 5
mkdir -p app/build/outputs/device
adb exec-out screencap -p > app/build/outputs/device/screen.png
if ! adb shell ps -A 2>/dev/null | grep -q "$app" && ! adb shell ps | grep -q "$app"; then
  adb logcat -d -b crash,main | tail -100
  echo "The app is not running after launch" >&2
  exit 1
fi
