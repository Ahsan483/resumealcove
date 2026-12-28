#!/usr/bin/env bash
# Installs the app on a running emulator, opens the sample data and saves a file.
set -u
pkg=$2
fail() { echo "::error::$1"; adb logcat -d | grep -E "chromium|AndroidRuntime|CPSELFTEST|Desk" | tail -40; exit 1; }
adb install -r "$1" || fail "adb install failed"
adb logcat -c
adb shell am start -W -n "$pkg/com.codeprojects.desk.MainActivity" --ez selftest true || fail "the app did not start"
for i in $(seq 1 30); do
  sleep 3
  line=$(adb logcat -d -s CPSELFTEST:I | grep -oE "(PASS|FAIL) .*")
  [ -n "$line" ] && break
done
adb exec-out screencap -p > android-screen.png
echo "$line"
case "$line" in PASS*) ;; *) fail "self test: $line" ;; esac
