#!/usr/bin/env bash
set -euo pipefail

package=com.kraat.lostfilmnewtv
adb devices -l

# -change-locale restarts the framework after sys.boot_completed first becomes 1.
wait_for_package_manager() {
    local deadline=$((SECONDS + 90)) ready=0
    until (( SECONDS >= deadline )); do
        if timeout 5s adb shell pm path android | grep -q '^package:'; then
            ready=$((ready + 1))
            if (( ready == 2 )); then return 0; fi
        else
            ready=0
        fi
        sleep 2
    done
    echo "Package Manager did not become ready within 90 seconds" >&2
    return 1
}

disable_animations() {
    local scale
    for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
        timeout 5s adb shell settings put global "$scale" 0.0 || return 1
    done
}

# Apply settings after the framework restart, with the same readiness check as APK install.
for attempt in 1 2 3; do
    wait_for_package_manager
    if disable_animations; then break; fi
    if (( attempt == 3 )); then
        echo "Could not disable emulator animations after three attempts" >&2
        exit 1
    fi
    sleep 3
done

for attempt in 1 2 3; do
    wait_for_package_manager
    if output=$(adb install -r app/build/outputs/apk/release/app-release.apk 2>&1); then
        echo "$output"
        break
    fi
    echo "$output" >&2
    if (( attempt == 3 )) || ! grep -Eqi "Broken pipe|device offline|Can't find service: package" <<< "$output"; then
        exit 1
    fi
    echo "Transient ADB error, retrying installation ($((attempt + 1))/3)" >&2
    sleep 3
done

start=$(adb shell am start -W -S -n "$package/.MainActivity")
echo "$start"
grep -q 'Status: ok' <<< "$start"
pid=$(adb shell pidof "$package")
test -n "$pid"
sleep 8
test "$(adb shell pidof "$package")" = "$pid"
adb shell dumpsys activity activities | grep -E "(mResumedActivity|topResumedActivity).*com\.kraat\.lostfilmnewtv/.*MainActivity"
