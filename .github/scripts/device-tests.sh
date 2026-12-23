#!/usr/bin/env bash
# Runs the tests on the connected device and writes any failure into the log, where it can be read without a download.
set -uo pipefail

./gradlew :app:connectedDebugAndroidTest
status=$?
mkdir -p app/build/outputs/device
adb pull /data/local/tmp/gyeol-screens app/build/outputs/device/ || true
echo "What the app noticed:"
adb logcat -d -s Gyeol:W AndroidRuntime:E | grep -v $'\tat ' | tail -n 60
[ $status = 0 ] && exit 0
find app/build/outputs/androidTest-results -name '*.xml' -exec grep -B 1 -A 12 -h -E '<(failure|error)' {} + | cut -c1-400
exit $status
