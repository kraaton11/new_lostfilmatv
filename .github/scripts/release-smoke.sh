#!/usr/bin/env bash
set -euo pipefail

package=com.kraat.lostfilmnewtv
adb devices -l
adb install -r app/build/outputs/apk/release/app-release.apk
start=$(adb shell am start -W -S -n "$package/.MainActivity")
echo "$start"
grep -q 'Status: ok' <<< "$start"
pid=$(adb shell pidof "$package")
test -n "$pid"
sleep 8
test "$(adb shell pidof "$package")" = "$pid"
adb shell dumpsys activity activities | grep -E "(mResumedActivity|topResumedActivity).*com\.kraat\.lostfilmnewtv/.*MainActivity"
