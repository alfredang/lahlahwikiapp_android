#!/usr/bin/env bash
# Runs the UI tests on the connected emulator and copies their screenshots to shots/.
# Installs by hand instead of `connectedDebugAndroidTest`, which removes the app and the screenshots with it.
set -uo pipefail
cd "$(dirname "$0")/.."
PKG=sg.com.tertiarycourses.lahlahwiki.debug
OUT=app/build/outputs/apk
mkdir -p shots
# A slow emulator's launcher often stops responding, and its dialog would cover the app. A hang or crash of the
# app itself still fails the tests and is kept in crash.txt.
adb shell settings put global hide_error_dialogs 1
adb shell am force-stop com.google.android.apps.nexuslauncher
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941 >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
adb install -r -t $OUT/debug/app-debug.apk && adb install -r -t $OUT/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -c
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee shots/result.txt
adb exec-out screencap -p > shots/last.png
adb pull /sdcard/Android/data/$PKG/files/shots/. shots/ || true
adb logcat -d -b crash > shots/crash.txt
grep -q '^OK (' shots/result.txt
