#!/usr/bin/env bash
# Run by .github/workflows/screenshots.yml inside a booted emulator. Installs the debug APK, makes it
# the home app, seeds sample content (debug builds only) and captures each main screen.
set -uo pipefail

PKG=dev.bags156.launcher
OUT=shots
mkdir -p "$OUT"

adb shell settings put system screen_off_timeout 1800000 || true
adb shell svc power stayon true || true
adb shell wm dismiss-keyguard || true
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell cmd role add-role-holder android.app.role.HOME "$PKG" || true
adb shell pm grant "$PKG" android.permission.READ_CONTACTS || true
adb shell pm grant "$PKG" android.permission.READ_CALENDAR || true

shoot() {
  sleep "${2:-3}"
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "captured $1"
}

demo() { adb shell am start -W -a dev.bags156.launcher.DEMO -n "$PKG/.MainActivity" "$@" > /dev/null; }

# First run, before anything is set up.
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
shoot 00-first-run 6
adb shell input keyevent KEYCODE_BACK

demo --es screen home
shoot 01-home 5
adb shell input keyevent KEYCODE_HOME
shoot 02-home-after-home-key 3

demo --es screen edit
shoot 03-edit 4

demo --es screen drawer
shoot 04-drawer 4
adb shell input keyevent KEYCODE_BACK
sleep 1

demo --es screen search --es query "135 f in c"
shoot 05-search-convert 4
adb shell input keyevent KEYCODE_HOME; sleep 1
demo --es screen search --es query "6:30"
shoot 06-search-alarm 4
adb shell input keyevent KEYCODE_HOME; sleep 1
demo --es screen search --es query "set"
shoot 07-search-apps 4
adb shell input keyevent KEYCODE_HOME; sleep 1
demo --es screen search --es query "1240*0.22"
shoot 08-search-calc 4
adb shell input keyevent KEYCODE_HOME; sleep 1

demo --es screen look
shoot 09-look 4
adb shell input swipe 540 1900 540 600 500
shoot 10-look-lower 2
demo --es screen modes
shoot 11-modes 4
demo --es screen gestures
shoot 12-gestures 4
demo --es screen settings
shoot 13-settings 4
demo --es screen onboarding
shoot 14-onboarding 4

# Long-press an empty spot: edit mode, as a person would get there.
demo --es screen home
sleep 3
adb shell input swipe 540 1500 541 1501 900
shoot 15-longpress-edit 2

adb logcat -d -t 400 | grep -E "AndroidRuntime|FATAL|launcher" > "$OUT/logcat.txt" || true
