#!/usr/bin/env bash
# Runs the tests on the connected device and writes any failure into the log, where it can be read without a download.
set -uo pipefail

# When the tests stand still, this says where before giving up.
stuck="$(mktemp -u)"
report_standstill() {
  sleep 720 || return # Stopped, because the tests are done.
  touch "$stuck"
  echo "The tests stand still. Last ones to start:"
  adb logcat -d -s TestRunner:I | grep -E 'started|finished' | tail -n 4
  adb root; adb wait-for-device
  for process in $(adb shell ps | grep io.github.lsk0522.gyeol | awk '{print $2}'); do adb shell kill -3 "$process"; done
  sleep 5
  adb shell 'cat /data/anr/* 2>/dev/null' | grep -A 40 -E '^"(main|Instr|photo engine|DefaultDispatcher|.*[Tt]est)' | cut -c1-200 | head -n 400
  adb logcat -d | tail -n 80 | cut -c1-240
  pkill -f connectedDebugAndroidTest
}

# On the old Android, sending a large APK sometimes never ends. Nothing has been tested then, so it is sent again.
unsent="$(mktemp -u)"
report_unsent() {
  sleep 200 || return
  adb logcat -d -s TestRunner:I | grep -q 'started' && return
  echo "The app did not arrive on the device. What it is doing:"
  adb shell 'ps | grep -E "dex2oat|installd|adbd"; ls -l /data/local/tmp /data/app/vmdl*' | cut -c1-200
  adb logcat -d | grep -iE 'PackageManager|installd|dex2oat|PackageInstaller|adbd|lowmem' | tail -n 25 | cut -c1-240
  touch "$unsent"
  adb reconnect
}

# The first large file after a start is the one that gets stuck, and what follows on a new connection arrives. So the
# app is sent once before Gradle does it, which would wait for its own attempt without end.
send_ahead() {
  for sending in 1 2 3 4 5 6; do
    timeout 60 adb install -r -t app/build/outputs/apk/debug/app-debug.apk && return
    echo "Sending the app ahead got stuck, attempt $sending"
    adb reconnect
    sleep 2
    adb wait-for-device
  done
}

for try in 1 2 3; do
  send_ahead
  rm -f "$unsent"
  report_standstill &
  watcher=$!
  report_unsent &
  sender=$!
  ./gradlew :app:connectedDebugAndroidTest
  status=$?
  pkill -P $sender
  pkill -P $watcher
  [ -e "$unsent" ] || break
  echo "Attempt $try ended before any test began"
done
mkdir -p app/build/outputs/device
adb pull /data/local/tmp/gyeol-screens app/build/outputs/device/ || true
echo "What the app noticed:"
adb logcat -d -s Gyeol:W AndroidRuntime:E | grep -v $'\tat ' | tail -n 60
# Gradle also calls it a success when the connection broke before any test ran.
count() { grep -ohE '<testcase ' -r "$1" --include '*.xml' 2>/dev/null | wc -l; }
ran="$(count app/build/outputs/androidTest-results)"
api="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
# Some tests are only meant for newer Androids.
meant="$(cat $(find app/src/androidTest app/src/sharedTest -name '*.kt') | awk -v api="$api" '
  /@SdkSuppress\(minSdkVersion = [0-9]+\)/ { least = $0; gsub(/[^0-9]/, "", least); if (least + 0 > api + 0) newer++ }
  /^ *@Test/ { all++ }
  END { print all - newer }')"
echo "Ran $ran of $meant tests"
if [ -e "$stuck" ] || [ -z "$api" ] || [ "$ran" -lt "$meant" ]; then status=1; fi
[ $status = 0 ] && exit 0
echo "What crashed, also in Android itself:"
adb logcat -d -b crash | tail -n 80 | cut -c1-240
find app/build/outputs/androidTest-results -name '*.xml' -exec grep -B 1 -A 12 -h -E '<(failure|error)' {} + | cut -c1-400
exit $status
