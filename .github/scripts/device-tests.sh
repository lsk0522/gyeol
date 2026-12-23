#!/usr/bin/env bash
# Runs the tests on the connected device and writes any failure into the log, where it can be read without a download.
set -uo pipefail

# The tests take about a minute. When they stand still, this says where before giving up.
report_standstill() {
  sleep 360
  echo "The tests stand still. Last ones to start:"
  adb logcat -d -s TestRunner:I | grep -E 'started|finished' | tail -n 4
  adb root; adb wait-for-device
  for process in $(adb shell ps | grep io.github.lsk0522.gyeol | awk '{print $2}'); do adb shell kill -3 "$process"; done
  sleep 5
  adb shell 'cat /data/anr/* 2>/dev/null' | grep -A 40 -E '^"(main|Instr|photo engine|DefaultDispatcher|.*[Tt]est)' | cut -c1-200 | head -n 400
  adb logcat -d | tail -n 80 | cut -c1-240
  pkill -f connectedDebugAndroidTest
}

status=0
for round in 1 2 3 4 5; do # TEMPORARY: five rounds, to catch a rare standstill
  report_standstill &
  watcher=$!
  ./gradlew :app:connectedDebugAndroidTest | grep -v "UP-TO-DATE"
  status=$?
  pkill -P $watcher; kill $watcher 2>/dev/null
  echo "Round $round ended with $status"
  [ $status = 0 ] || break
done
mkdir -p app/build/outputs/device
adb pull /data/local/tmp/gyeol-screens app/build/outputs/device/ || true
echo "What the app noticed:"
adb logcat -d -s Gyeol:W AndroidRuntime:E | grep -v $'\tat ' | tail -n 60
[ $status = 0 ] && exit 0
find app/build/outputs/androidTest-results -name '*.xml' -exec grep -B 1 -A 12 -h -E '<(failure|error)' {} + | cut -c1-400
exit $status
