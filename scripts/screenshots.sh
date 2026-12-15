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
# Search with a query that has spaces (adb shell splits arguments, so quote it for the device shell).
search() { adb shell "am start -W -a dev.bags156.launcher.DEMO -n $PKG/.MainActivity --es screen search --es query '$1'" > /dev/null; }

# Taps the centre of the first on-screen element whose text or description contains $1, ignoring case.
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml > ui.xml
  local point
  point=$(python3 - "$1" "${2:-first}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
needle = sys.argv[1].lower()
try:
    nodes = list(ET.parse("ui.xml").iter("node"))
except ET.ParseError:
    nodes = []
def label(n): return ((n.get("text") or "") + " " + (n.get("content-desc") or "")).lower()
exact = [n for n in nodes if needle == (n.get("text") or "").lower() or needle == (n.get("content-desc") or "").lower()]
partial = [n for n in nodes if needle in label(n)]
pick = (exact or partial)
if len(sys.argv) > 2 and sys.argv[2] == "last":
    pick = pick[-1:]
for node in pick[:1]:
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    print((x1 + x2) // 2, (y1 + y2) // 2)
PY
)
  if [ -n "$point" ]; then adb shell input tap $point; else echo "text not found: $1"; fi
}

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

search "135 f in c"
shoot 05-search-convert 4
adb shell input keyevent KEYCODE_HOME; sleep 1
search "6:30"
shoot 06-search-alarm 4
adb shell input keyevent KEYCODE_HOME; sleep 1
search "set"
shoot 07-search-apps 4
adb shell input keyevent KEYCODE_HOME; sleep 1
search "1240*0.22"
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

# Real gestures on the real home screen.
SIZE=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
W=${SIZE%x*}; H=${SIZE#*x}
demo --es screen home
sleep 3
adb shell input keyevent KEYCODE_HOME; sleep 2
# Swipe up from the empty middle: the drawer should open.
adb shell input swipe $((W / 2)) $((H * 75 / 100)) $((W / 2)) $((H * 30 / 100)) 250
shoot 15-swipe-up-drawer 3
# Pull down at the top of the list: it should close (Back first only hides the keyboard).
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input swipe $((W / 2)) $((H * 35 / 100)) $((W / 2)) $((H * 85 / 100)) 300
shoot 16-pulled-closed 3
adb shell cmd statusbar collapse || true
sleep 1
# Long-press an empty spot: edit mode.
adb shell input swipe $((W / 2)) $((H * 79 / 100)) $((W / 2 + 1)) $((H * 79 / 100 + 1)) 900
shoot 17-longpress-edit 2
# Add a widget the way a person would: Add block, Android widget, pick one, allow it.
tap_text "Add block"
shoot 18-add-block 2
tap_text "Android widget"
shoot 19-widget-picker 4
tap_text "Search widgets"
adb shell input text analog
sleep 2
adb shell input keyevent KEYCODE_BACK
shoot 19b-widget-search 2
tap_text "Analog" last || true
sleep 2
shoot 20-bind-dialog 2
tap_text "Create" || true
sleep 3
# The clock widget asks for a face first; pick one and it returns to the home screen.
tap_text "Scallop" || true
sleep 2
tap_text "Done" || true
shoot 21-widget-added 4
tap_text "Done"
shoot 22-home-with-widget 3
adb shell input swipe $((W / 2)) $((H * 60 / 100)) $((W / 2)) $((H * 30 / 100)) 400
shoot 22b-home-scrolled 2
# The mode menu from the chip at the top.
tap_text "Everyday"
shoot 23-mode-menu 3
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout.txt" 2>&1 || true

adb logcat -d -t 400 | grep -E "AndroidRuntime|FATAL|LauncherWidgets|ActivityTaskManager.*(launcher|deskclock)" > "$OUT/logcat.txt" || true
