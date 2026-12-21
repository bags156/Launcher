#!/usr/bin/env bash
# Run by .github/workflows/screenshots.yml inside a booted emulator. Installs the debug APK, makes it
# the home app, seeds sample content (debug builds only) and captures each main screen.
set -uo pipefail

PKG=dev.bags156.launcher
OUT=shots
mkdir -p "$OUT"
SIZE=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
W=${SIZE%x*}; H=${SIZE#*x}

adb shell settings put system screen_off_timeout 1800000 || true
adb shell svc power stayon true || true
adb shell wm dismiss-keyguard || true
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell cmd role add-role-holder android.app.role.HOME "$PKG" || true
# The stock launcher sometimes shows a "not responding" box over the screenshots; it is not needed here.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher > /dev/null 2>&1 || true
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
pick = exact if sys.argv[2] == "exact" else (exact or partial)
if len(sys.argv) > 2 and sys.argv[2] == "last":
    pick = pick[-1:]
for node in pick[:1]:
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    print((x1 + x2) // 2, (y1 + y2) // 2)
PY
)
  if [ -n "$point" ]; then adb shell input tap $point; else echo "text not found: $1"; return 1; fi
}


# Locate the slider by its accessible name: Compose may expose its container as a View.
set_icon_size() {
  demo --es screen look
  sleep 2
  local slider="" sx sy ex
  for attempt in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb shell cat /sdcard/ui.xml > "$OUT/icon-size-ui.txt"
    slider=$(python3 - "$OUT/icon-size-ui.txt" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for node in ET.parse(sys.argv[1]).iter("node"):
    if "Icon size" in (node.get("content-desc") or ""):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        if y2 - y1 >= 80 and x2 > x1:
            # Accessibility bounds extend past the track; tap safely inside each end.
            inset = (x2 - x1) // 16
            print(x1 + inset, (y1 + y2) // 2, x2 - inset)
            break
PY
)
    [ -n "$slider" ] && break
    adb shell input swipe $((W / 2)) $((H * 75 / 100)) $((W / 2)) $((H * 50 / 100)) 300
    sleep 1
  done
  if [ -z "$slider" ]; then
    shoot icon-size-slider-missing 0
    echo "Icon size slider not found"
    exit 1
  fi
  read -r sx sy ex <<< "$slider"
  if [ "$1" -eq 60 ]; then
    adb shell input tap "$sx" "$sy"
  else
    adb shell input tap "$ex" "$sy"
  fi
  sleep 1
  adb shell "run-as $PKG cat files/launcher.json" > "$OUT/icon-size-after-slider.txt"
  python3 - "$OUT/icon-size-after-slider.txt" "$1" <<'PY'
import json, sys
size = json.load(open(sys.argv[1]))["settings"]["iconSizePercent"]
assert size == int(sys.argv[2]), f"Slider did not change icon size: {size}"
PY
  if [ "$?" -ne 0 ]; then shoot icon-size-slider-failed 0; exit 1; fi
}

select_icon_shape() {
  demo --es screen look
  sleep 2
  local selected=false
  for attempt in 1 2 3 4; do
    if tap_text "$1" exact; then selected=true; break; fi
    adb shell input swipe $((W / 2)) $((H * 78 / 100)) $((W / 2)) $((H * 51 / 100)) 400
    sleep 1
  done
  if [ "$selected" != true ]; then shoot icon-shape-control-missing 0; exit 1; fi
  sleep 1
  adb exec-out run-as "$PKG" cat files/launcher.json > "$OUT/icon-shape-selection.txt"
  python3 - "$OUT/icon-shape-selection.txt" "$2" <<'PY'
import json, sys
shape = json.load(open(sys.argv[1]))["settings"]["iconShape"]
assert shape == sys.argv[2], f"Expected {sys.argv[2]}, got {shape}"
PY
  if [ "$?" -ne 0 ]; then shoot icon-shape-selection-failed 0; exit 1; fi
}

# Exercise the rasterizer independently of the emulator's default icon mask.
adb shell am start -W -n "$PKG/.IconRenderingCheckActivity" > /dev/null
# The check writes its result just after it starts; wait for it rather than racing it.
for attempt in 1 2 3 4 5 6 7 8 9 10; do
  adb exec-out run-as "$PKG" cat files/icon-shape-checks.json > "$OUT/icon-shape-checks.txt" 2>/dev/null
  python3 -c 'import json,sys; json.load(open(sys.argv[1]))' "$OUT/icon-shape-checks.txt" 2>/dev/null && break
  sleep 1
done
python3 - "$OUT/icon-shape-checks.txt" <<'PY'
import json, sys
result = json.load(open(sys.argv[1]))
print(result)
assert result["passed"], result
PY
if [ "$?" -ne 0 ]; then exit 1; fi
for probe in icon-probe-round.png icon-probe-rounded-square.png; do
  adb exec-out run-as "$PKG" cat "files/$probe" > "$OUT/$probe"
done

wait_for_drive() {
  local expected=$1 actual
  for attempt in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb shell cat /sdcard/ui.xml > ui.xml
    if grep -q 'package="dev.bags156.launcher"' ui.xml; then
      actual=off
      if grep -q 'text="Android Auto connected"' ui.xml; then
        actual=on
      elif grep -q 'text="Use phone"' ui.xml; then
        actual=manual
      fi
      if [ "$actual" = "$expected" ]; then return 0; fi
    fi
    sleep 1
  done
  shoot drive-check-failed 0
  echo "Expected Drive to be $expected"
  exit 1
}

sleep_and_wake() {
  adb shell input keyevent KEYCODE_SLEEP
  sleep "${1:-1}"
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
  adb shell input keyevent KEYCODE_HOME
  sleep 1
}

# First run, before anything is set up.
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
shoot 00-first-run 6
adb shell input keyevent KEYCODE_BACK

demo --es screen home --es background black
shoot 01-home-black-hint 5

# Glass over a photo from here on.
demo --es screen home --es background photo
shoot 02-home-glass 5
adb shell input keyevent KEYCODE_HOME
shoot 02b-home-after-home-key 3

# Use phone also pauses Drive when it was picked by hand and there is no car connection.
demo --ez androidAuto false
tap_text "Mode: Everyday" exact || exit 1
tap_text "Drive" exact || exit 1
wait_for_drive manual
tap_text "Use phone" exact || exit 1
wait_for_drive off
sleep_and_wake
wait_for_drive manual
demo --es screen home --es background photo

# Simulated Android Auto connection. The actual home UI handles the tiles and session controls.
demo --ez androidAuto true
wait_for_drive on
shoot 39-drive 2
tap_text "Drive settings" exact || exit 1
tap_text "Voice app" exact || exit 1
tap_text "Chrome" exact || exit 1
sleep 1
adb exec-out run-as "$PKG" cat files/launcher.json > "$OUT/drive-shortcut.txt"
python3 - "$OUT/drive-shortcut.txt" <<'PY'
import json, sys
shortcut = json.load(open(sys.argv[1]))["settings"]["driveApps"]["VOICE"]
assert shortcut.startswith("com.android.chrome/"), shortcut
PY
if [ "$?" -ne 0 ]; then exit 1; fi
adb shell input keyevent KEYCODE_HOME
wait_for_drive on
if ! grep -q 'text="Chrome"' ui.xml || grep -q 'text="Voice"' ui.xml; then
  shoot drive-custom-label-failed 0
  echo "Drive tile should show Chrome in place of Voice"
  exit 1
fi
tap_text "Use phone" exact || exit 1
wait_for_drive off
# Visiting another app leaves the pause active until the phone actually sleeps.
adb shell am start -W -a android.settings.SETTINGS > /dev/null || exit 1
adb shell input keyevent KEYCODE_HOME
wait_for_drive off
adb shell am start -W -a android.settings.SETTINGS > /dev/null || exit 1
sleep_and_wake 4
wait_for_drive on
tap_text "Skip this trip" exact || exit 1
sleep_and_wake
wait_for_drive off
adb shell am force-stop "$PKG"
demo --ez androidAuto true
wait_for_drive off
demo --ez androidAuto false
trip_ended=false
for attempt in {1..12}; do
  if adb exec-out run-as "$PKG" cat shared_prefs/drive_session.xml | grep -q 'name="skipped" value="false"'; then
    trip_ended=true
    break
  fi
  sleep 1
done
if [ "$trip_ended" != true ]; then
  echo "Expected disconnect to clear Skip this trip"
  exit 1
fi
demo --ez androidAuto true
wait_for_drive on
demo --ez androidAuto false --ez disableDrive true
wait_for_drive off

# Save a place through Workday settings, then enter and leave it with GPS fixes from the emulator.
wait_for_location_mode() {
  local expected=$1 latitude=$2
  local marker="content-desc=\"Mode: $expected\""
  if [ "$expected" = Quiet ]; then marker='text="Do Not Disturb"'; fi
  for attempt in 1 2 3 4 5 6 7 8; do
    adb emu geo fix -122.084 "$latitude" > /dev/null || exit 1
    sleep 3
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb shell cat /sdcard/ui.xml > ui.xml
    if grep -Fq "$marker" ui.xml; then return 0; fi
  done
  shoot location-mode-failed 0
  echo "Expected mode $expected after GPS update"
  exit 1
}

adb shell cmd location set-location-enabled true || exit 1
demo --es screen modes
tap_text "Workday" exact || exit 1
tap_text "At a place" exact || exit 1
tap_text "Use current location" exact || exit 1
saved_place=false
for attempt in 1 2 3 4; do
  adb emu geo fix -122.084 37.422 > /dev/null || exit 1
  sleep 2
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml > ui.xml
  if grep -q 'text="Replace with current location"' ui.xml; then saved_place=true; break; fi
done
if [ "$saved_place" != true ]; then shoot location-save-failed 0; exit 1; fi
tap_text "Enable location mode" exact || exit 1
shoot 40-location-settings 0
adb shell input keyevent KEYCODE_HOME
wait_for_location_mode Workday 37.422
if ! grep -q 'content-desc="Clock"' ui.xml; then
  shoot shared-pins-failed 0
  echo "Expected Workday to show Clock from Everyday's second pinned row"
  exit 1
fi
shoot 41-location-workday 0
# Wake after the normal GPS cache window without injecting a new fix.
sleep_and_wake 32
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
if ! grep -Fq 'content-desc="Mode: Workday"' ui.xml; then
  shoot workday-unlock-failed 0
  echo "Expected Workday on Home after unlock without a new GPS fix"
  exit 1
fi
adb shell cmd notification set_dnd on || exit 1
wait_for_location_mode Workday 37.422
wait_for_location_mode Quiet 37.432
adb shell cmd notification set_dnd off || exit 1
wait_for_location_mode Everyday 37.432
demo --es screen modes
tap_text "Workday mode" exact || exit 1
demo --es screen home --es background photo

# Exercise the size control before the longer general walkthrough.
set_icon_size 60
shoot 31-icons-small-setting 2
select_icon_shape "Rounded square" ROUNDED_SQUARE
shoot 37-icon-shape-setting 2
adb shell input keyevent KEYCODE_HOME
shoot 32-icons-small-home 2
demo --es screen drawer
shoot 33-icons-small-drawer 2
search "set"
shoot 34-icons-small-search 2
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am force-stop "$PKG"
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
shoot 35-icons-small-restarted 3
adb shell "run-as $PKG cat files/launcher.json" > "$OUT/icon-size-after-restart.txt"
python3 - "$OUT/icon-size-after-restart.txt" <<'PY'
import json, sys
settings = json.load(open(sys.argv[1]))["settings"]
assert settings["iconSizePercent"] == 60, settings
assert settings["iconShape"] == "ROUNDED_SQUARE", settings
PY
if [ "$?" -ne 0 ]; then exit 1; fi

select_icon_shape "Round" CIRCLE
shoot 38-icon-shape-round 2
select_icon_shape "App's own" DEFAULT
set_icon_size 100
shoot 36-icons-default-setting 2
# Back to round, the default, for the rest of the walkthrough.
select_icon_shape "Round" CIRCLE
adb shell input keyevent KEYCODE_HOME
sleep 2


demo --es screen edit
shoot 03-edit 4
demo --es screen edit --ez select true
shoot 03b-edit-selected 4
demo --es screen edit
sleep 2
# Drag the first pinned app onto the fourth slot.
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
PINS=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse("ui.xml").iter("node"))
except ET.ParseError:
    nodes = []
names = [(n.get("content-desc") or "")[6:] for n in nodes if (n.get("content-desc") or "").startswith("Unpin ")]
out = []
for name in names:
    for n in nodes:
        if (n.get("content-desc") or "") == name:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
            out.append(f"{(x1 + x2) // 2} {y1 + 70}")
            break
print(";".join(out[:4]))
PY
)
echo "pinned: $PINS"
FROM=${PINS%%;*}; TO=${PINS##*;}
if [ -n "$FROM" ] && [ "$FROM" != "$TO" ]; then
  FX=${FROM% *}; FY=${FROM#* }; TX=${TO% *}; TY=${TO#* }
  adb shell input motionevent DOWN $FX $FY
  for step in 1 2 3 4 5 6 7 8 9 10; do
    adb shell input motionevent MOVE $((FX + (TX - FX) * step / 10)) $((FY + (TY - FY) * step / 10 - 20))
  done
  shoot 03c-pin-dragging 0
  adb shell input motionevent UP $TX $((TY - 20))
  shoot 03d-pin-dropped 2
  adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout-after-pin-drag.txt" 2>&1 || true
fi

demo --es screen drawer
shoot 04-drawer 4
# Drawer favorites: hold the first one and drag it onto the third; then hold and let go for its menu.
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
FAVS=$(python3 - <<'PY'
import json, re, subprocess, xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse("ui.xml").iter("node"))
except ET.ParseError:
    nodes = []
# Favorites sit in the card between the search bar's buttons and the Favorites chip.
seen, out = False, []
for n in nodes:
    t = n.get("text") or ""
    d = n.get("content-desc") or ""
    if d == "Filter search": seen = True; continue
    if seen and t == "Favorites": break
    if seen and d and d not in ("Launcher settings", "Clear"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        out.append(f"{(x1 + x2) // 2} {y1 + 70}")
print(";".join(out[:3]))
PY
)
echo "favorites: $FAVS"
cp ui.xml "$OUT/ui-drawer.xml" || true
F1=$(echo "$FAVS" | cut -d';' -f1); F3=$(echo "$FAVS" | cut -d';' -f3)
if [ -n "$F1" ] && [ -n "$F3" ]; then
  AX=${F1% *}; AY=${F1#* }; BX=${F3% *}; BY=${F3#* }
  adb shell input motionevent DOWN $AX $AY
  sleep 1.0
  for step in 1 2 3 4 5 6 7 8; do adb shell input motionevent MOVE $((AX + (BX - AX) * step / 8)) $((AY + (BY - AY) * step / 8)); done
  shoot 04b-favorite-dragging 0
  adb shell input motionevent UP $BX $BY
  shoot 04c-favorite-dropped 2
  adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout-after-favorite-drag.txt" 2>&1 || true
  adb shell input swipe $AX $AY $AX $AY 900
  shoot 04d-favorite-menu 2
  adb shell input keyevent KEYCODE_BACK; sleep 1
fi
tap_text "Work"
shoot 04e-drawer-tag 2
tap_text "Work"
sleep 1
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
tap_text "Get started"; sleep 1
tap_text "Continue"; sleep 1
tap_text "Continue"; sleep 1
shoot 14b-onboarding-photo 3
adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK

# Real gestures on the real home screen.
demo --es screen home
sleep 3
adb shell input keyevent KEYCODE_HOME; sleep 2
# Swipe up from the empty middle: the drawer should open, without the keyboard.
adb logcat -c || true
X=$((W / 2)); Y=$((H * 75 / 100))
adb shell input motionevent DOWN $X $Y
for step in 1 2 3 4 5 6; do adb shell input motionevent MOVE $X $((Y - step * 60)); done
shoot 15a-swipe-midway 0
for step in 7 8 9 10 11 12 13 14 15 16 17 18; do adb shell input motionevent MOVE $X $((Y - step * 60)); done
adb shell input motionevent UP $X $((Y - 18 * 60))
shoot 15-swipe-up-drawer 3
adb logcat -d -s LauncherGestures > "$OUT/gestures-slow.txt" || true
adb shell input keyevent KEYCODE_HOME; sleep 2
# The same, fast.
adb logcat -c || true
adb shell input swipe $((W / 2)) $((H * 75 / 100)) $((W / 2)) $((H * 30 / 100)) 250
shoot 15b-fast-swipe-drawer 3
adb logcat -d -s LauncherGestures > "$OUT/gestures-fast.txt" || true
# Pull down at the top of the list: it should close.
adb shell input swipe $((W / 2)) $((H * 25 / 100)) $((W / 2)) $((H * 85 / 100)) 300
shoot 16-pulled-closed 3
adb shell cmd statusbar collapse || true
sleep 1
# The dock's search button opens the drawer with the keyboard.
tap_text "Search"
shoot 16b-dock-search 3
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_HOME; sleep 2
# Long-press the note and drag it up in one motion: it should move above the clock.
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
POINT=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse("ui.xml").iter("node"))
except ET.ParseError:
    nodes = []
for n in nodes:
    t = (n.get("text") or "")
    if "Coffee beans" in t:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
echo "note at: $POINT"
if [ -n "$POINT" ]; then
  X=${POINT% *}; Y=${POINT#* }
  # Hold still past the long-press, then move: one continuous gesture.
  adb logcat -c || true
  adb shell input motionevent DOWN $X $Y
  sleep 1.2
  for step in 1 2 3 4 5 6 7 8 9 10 11 12; do adb shell input motionevent MOVE $X $((Y - step * 40)); sleep 0.05; done
  shoot 16c-dragging 0
  adb shell input motionevent UP $X $((Y - 480))
  shoot 16d-dropped 2
  adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout-after-drag.txt" 2>&1 || true
  adb logcat -d -s LauncherGestures > "$OUT/gestures-drag.txt" || true
  tap_text "Done"
  sleep 1
fi
# Long-press an empty spot (between the blocks and the app rows): edit mode.
adb shell input swipe $((W / 2)) $((H * 52 / 100)) $((W / 2 + 1)) $((H * 52 / 100 + 1)) 900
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
adb shell input keyevent KEYCODE_HOME; sleep 2
# The mode menu from the chip at the top.
tap_text "Everyday"
shoot 23-mode-menu 3
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout.txt" 2>&1 || true

# The minute turning on the glass clock: frames just before, during and after.
demo --es screen home
sleep 1
SEC=$(adb shell date +%S | tr -d '\r')
WAIT=$((59 - 10#$SEC))
[ "$WAIT" -gt 0 ] && sleep $WAIT
adb exec-out screencap -p > "$OUT/30a-minute-before.png"
sleep 0.9
adb exec-out screencap -p > "$OUT/30b-minute-turning.png"
adb exec-out screencap -p > "$OUT/30c-minute-turning.png"
sleep 1
adb exec-out screencap -p > "$OUT/30d-minute-after.png"

# Scroll the drawer down, close it, open it again: it should open at the top.
demo --es screen drawer
sleep 2
adb shell input swipe $((W / 2)) $((H * 80 / 100)) $((W / 2)) $((H * 20 / 100)) 300
sleep 1
adb shell input swipe $((W / 2)) $((H * 80 / 100)) $((W / 2)) $((H * 20 / 100)) 300
shoot 26c-drawer-scrolled 2
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell input swipe $((W / 2)) $((H * 60 / 100)) $((W / 2)) $((H * 25 / 100)) 300
shoot 26d-drawer-reopened 3
adb shell dumpsys input_method | grep -E "mInputShown|mIsInputViewShown" > "$OUT/keyboard-after-swipe.txt" 2>&1 || true
adb shell input keyevent KEYCODE_HOME; sleep 2
# Search from the home screen, open the top app with Enter, come back, then swipe: no keyboard.
tap_text "Search"; sleep 2
adb shell input text "set"; sleep 1
adb shell input keyevent KEYCODE_ENTER; sleep 3
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell input swipe $((W / 2)) $((H * 60 / 100)) $((W / 2)) $((H * 25 / 100)) 300
shoot 26e-swipe-after-search 3
adb shell dumpsys input_method | grep -E "mInputShown|mIsInputViewShown" > "$OUT/keyboard-after-search-then-swipe.txt" 2>&1 || true
adb shell input keyevent KEYCODE_HOME; sleep 2

# Sideways across the pinned rows: next mode, then back to automatic. Sideways on the most-used
# row flips it to the next apps instead.
most_used() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml > ui.xml
  python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse("ui.xml").iter("node"):
    d = n.get("content-desc") or ""
    if d.startswith("Most used, page"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print(x1, y1, x2, y2, d)
        break
PY
}
has_desc() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml > ui.xml
  grep -Fq "content-desc=\"$1" ui.xml
}
demo --es screen home
sleep 2
read -r MX1 MY1 MX2 MY2 MDESC <<< "$(most_used)"
if [ -z "$MY2" ]; then shoot most-used-missing 0; echo "Expected the most-used row"; exit 1; fi
echo "most used: $MDESC"
PIN_Y=$((MY1 - 110))
adb shell input swipe $((W * 85 / 100)) $PIN_Y $((W * 15 / 100)) $PIN_Y 300
shoot 27-rows-swipe-left 2
adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout-after-rows-left.txt" 2>&1 || true
adb shell input swipe $((W * 15 / 100)) $PIN_Y $((W * 85 / 100)) $PIN_Y 300
shoot 27b-rows-swipe-right 2
adb shell "run-as $PKG cat files/launcher.json" > "$OUT/layout-after-rows-right.txt" 2>&1 || true
demo --es screen home
sleep 2
read -r MX1 MY1 MX2 MY2 MDESC <<< "$(most_used)"
case "$MDESC" in *"page 1 of 1") shoot most-used-one-page 0; echo "Expected more than one page of most-used apps"; exit 1;; esac
ROW_Y=$(((MY1 + MY2) / 2))
adb shell input swipe $((W * 80 / 100)) $ROW_Y $((W * 20 / 100)) $ROW_Y 300
sleep 1
read -r _ _ _ _ MDESC2 <<< "$(most_used)"
shoot 27c-most-used-page-2 0
case "$MDESC2" in *"page 2 of"*) ;; *) echo "Expected page 2 after swiping the most-used row, got: $MDESC2"; exit 1;; esac
adb shell input swipe $((W * 20 / 100)) $ROW_Y $((W * 80 / 100)) $ROW_Y 300
sleep 1
read -r _ _ _ _ MDESC3 <<< "$(most_used)"
case "$MDESC3" in *"page 1 of"*) ;; *) echo "Expected page 1 after swiping back, got: $MDESC3"; exit 1;; esac
# Keep the first most-used app off the row: it leaves straight away and the next app takes its slot.
row_apps() {
  python3 - "$MX1" "$MY1" "$MX2" "$MY2" <<'PY'
import re, sys, xml.etree.ElementTree as ET
x1, y1, x2, y2 = map(int, sys.argv[1:5])
found = []
for n in ET.parse("ui.xml").iter("node"):
    d = n.get("content-desc") or ""
    if not d or d.startswith("Most used"):
        continue
    a, b, c, e = map(int, re.findall(r"\d+", n.get("bounds")))
    if a >= x1 and c <= x2 and b >= y1 and e <= y2:
        found.append((a, (a + c) // 2, (b + e) // 2, d))
for a, x, y, d in sorted(found):
    print(x, y, d)
PY
}
read -r FX FY FIRST_APP <<< "$(row_apps | head -1)"
if [ -z "$FIRST_APP" ]; then echo "Expected apps in the most-used row"; exit 1; fi
echo "keeping $FIRST_APP off most used"
adb shell input swipe "$FX" "$FY" "$FX" "$FY" 900
sleep 1
tap_text "Don't show in most used" exact || exit 1
sleep 1
most_used > /dev/null
shoot 27c2-kept-off-most-used 0
if row_apps | cut -d' ' -f3- | grep -Fxq "$FIRST_APP"; then echo "$FIRST_APP should have left the most-used row"; exit 1; fi
adb shell "run-as $PKG cat files/launcher.json" | grep -q '"notFrequent":\[".\+' || { echo "Expected the app in notFrequent"; exit 1; }

# A distracting app waits behind the pause screen; Not now goes back home.
demo --es pauseApp com.android.chrome
demo --es screen home
sleep 2
tap_text "Chrome" exact || exit 1
sleep 1
if ! has_desc "Pause before Chrome"; then shoot pause-missing 0; echo "Expected the pause screen before Chrome"; exit 1; fi
shoot 27d-pause 0
sleep 5
shoot 27e-pause-ready 0
grep -q 'text="Open Chrome"' ui.xml || { adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml > ui.xml; }
if ! grep -q 'text="Open Chrome"' ui.xml; then echo "Expected Open Chrome after the countdown"; exit 1; fi
tap_text "Not now" exact || exit 1
sleep 1
if has_desc "Pause before Chrome"; then echo "Not now should close the pause screen"; exit 1; fi
demo --es pauseApp none

# A mode during calendar events: Study turns on while a (pretend) event is happening.
demo --es screen modes
tap_text "Study" exact || exit 1
tap_text "During calendar events" exact || exit 1
sleep 1
shoot 27f-calendar-trigger 0
adb shell input keyevent KEYCODE_HOME
demo --es calendarEvent Client
demo --es screen home
sleep 2
if ! has_desc "Mode: Study"; then shoot calendar-mode-failed 0; echo "Expected Study during the event"; exit 1; fi
shoot 27g-calendar-study 0
demo --es calendarEvent none
sleep 2
if ! has_desc "Mode: Everyday"; then shoot calendar-end-failed 0; echo "Expected Everyday after the event"; exit 1; fi
demo --es screen modes
tap_text "Study" exact || exit 1
tap_text "When I pick it" exact || exit 1
adb shell input keyevent KEYCODE_HOME

# Your apps: the stand-in app shares Oura's four numbers, a car and a mug, in one strip; Lock turns the car from unlocked to locked.
# The sample home first: it resets the blocks, and "signals on" then adds Your apps under the clock.
demo --es screen home
demo --es signals on
sleep 2
if ! has_desc "Car, Unlocked"; then shoot signals-missing 0; echo "Expected the Your apps block with the car"; exit 1; fi
grep -q 'content-desc="Readiness, 84"' ui.xml || { echo "Expected readiness in Your apps"; exit 1; }
shoot 27i-your-apps 0
tap_text "Lock Car" exact || exit 1
sleep 3
if ! has_desc "Car, Locked"; then shoot signals-lock-failed 0; echo "Expected the car to show Locked after Lock"; exit 1; fi
shoot 27j-your-apps-locked 0
# The strip as on the phone: Oura's four, the car and the weather, no mug.
demo --es signals five
sleep 2
has_desc "Car, Locked" || { shoot signals-five-failed 0; echo "Expected five values with the car"; exit 1; }
if grep -q 'content-desc="Mug, ' ui.xml; then echo "Expected no mug in the five values"; exit 1; fi
has_desc "Weather, 43°" || { echo "Expected the weather in the strip"; exit 1; }
shoot 27k-your-apps-five 0
# With the mug on as well: the weather makes room for it, six values in one line.
demo --es signals seven
sleep 2
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
python3 - <<'PY' || { shoot signals-seven-failed 0; exit 1; }
import re, xml.etree.ElementTree as ET
tops = {}
for n in ET.parse("ui.xml").iter("node"):
    d = n.get("content-desc") or ""
    for name in ("Readiness", "Sleep", "Activity", "Steps", "Car", "Weather", "Mug"):
        if d.startswith(name + ", "):
            tops[name] = int(re.findall(r"\d+", n.get("bounds"))[1])
assert "Weather" not in tops, f"expected the weather to make room for the mug, saw {sorted(tops)}"
assert len(tops) == 6, f"expected six values, saw {sorted(tops)}"
assert max(tops.values()) - min(tops.values()) < 20, f"expected one line, tops {tops}"
PY
shoot 27l-your-apps-mug 0
demo --es signals off

# Swipe right set to open apps, alongside the usual swipe up.
demo --es screen home --es gesture SWIPE_RIGHT=DRAWER
sleep 2
adb shell input swipe $((W * 15 / 100)) $((H * 40 / 100)) $((W * 85 / 100)) $((H * 40 / 100)) 250
sleep 2
if ! has_desc "Launcher settings"; then shoot swipe-right-apps-failed 0; echo "Expected swipe right to open apps"; exit 1; fi
shoot 27h-swipe-right-apps 0
adb shell input keyevent KEYCODE_HOME
demo --es screen home --es gesture SWIPE_RIGHT=NONE

# Tap the clock: alarms. Tap the date: calendar.
demo --es screen home
sleep 2
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
SPOTS=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse("ui.xml").iter("node"))
except ET.ParseError:
    nodes = []
clock = date = ""
for n in nodes:
    t, d = n.get("text") or "", n.get("content-desc") or ""
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    c = f"{(x1 + x2) // 2} {(y1 + y2) // 2}"
    if not clock and re.fullmatch(r"\d{1,2}:\d{2}", d): clock = c
    if not date and re.fullmatch(r"[A-Z][a-z]+day, [A-Z][a-z]+ \d{1,2}", t): date = c
print(f"{clock};{date}")
PY
)
echo "clock and date: $SPOTS"
CLOCK=${SPOTS%%;*}; DATE=${SPOTS##*;}
if [ -n "$CLOCK" ]; then adb shell input tap $CLOCK; shoot 29-tap-clock 3; adb shell input keyevent KEYCODE_HOME; sleep 2; fi
if [ -n "$DATE" ]; then adb shell input tap $DATE; shoot 29b-tap-date 3; adb shell input keyevent KEYCODE_HOME; sleep 2; fi

# Swipe left set to Do Not Disturb: on (minimal look), then off again. (A swipe, because the
# emulator's taps arrive too slowly to count as a double tap.)
adb shell cmd notification allow_dnd "$PKG" || true
demo --es screen home --es gesture SWIPE_LEFT=DND
sleep 2
adb shell input swipe $((W * 80 / 100)) $((H * 52 / 100)) $((W * 20 / 100)) $((H * 52 / 100)) 250
shoot 28-gesture-dnd-on 3
adb shell settings get global zen_mode > "$OUT/zen-after-first-swipe.txt" 2>&1 || true
adb shell input swipe $((W * 80 / 100)) $((H * 52 / 100)) $((W * 20 / 100)) $((H * 52 / 100)) 250
shoot 28b-gesture-dnd-off 3
adb shell settings get global zen_mode > "$OUT/zen-after-second-swipe.txt" 2>&1 || true
demo --es screen home --es gesture SWIPE_LEFT=NONE
# The gesture runs Do Not Disturb through the launcher's own Quiet mode, so it turns off again.
python3 - "$OUT/zen-after-first-swipe.txt" "$OUT/zen-after-second-swipe.txt" <<'PY'
import sys
first, second = (open(f).read().strip() for f in sys.argv[1:])
assert first not in ("0", ""), f"Do Not Disturb didn't turn on: zen_mode {first!r}"
assert second == "0", f"Do Not Disturb didn't turn off: zen_mode {second!r}"
PY
if [ "$?" -ne 0 ]; then exit 1; fi
adb shell cmd notification get_zen_rules > "$OUT/zen-rules.txt" 2>&1 || true

# Quiet hours on the Do Not Disturb mode.
demo --es screen quiet
shoot 28c-quiet-hours 2
adb shell input swipe $((W / 2)) $((H * 78 / 100)) $((W / 2)) $((H * 38 / 100)) 400
shoot 28d-quiet-hours-more 2
adb shell cmd notification get_zen_rules > "$OUT/zen-rules-quiet-hours.txt" 2>&1 || true
# Off again (it may have started, depending on the emulator's clock), so later steps start clean.
demo --es screen quiet --ez off true
sleep 2
adb shell cmd notification set_dnd off || true

# Do Not Disturb: the home screen should morph to the minimal look, and back when it's off.
adb shell cmd notification allow_listener "$PKG/$PKG.system.NotificationWatcher" || true
demo --es screen home
sleep 2
adb shell cmd notification set_dnd on
sleep 1
# Two notifications arrive while it's on, for the card afterwards.
adb shell cmd notification post -t "Lunch" missed-1 "Free at noon?" > /dev/null || true
adb shell cmd notification post -t "Invoice" missed-2 "Ready to review" > /dev/null || true
shoot 24a-dnd-morphing 0
shoot 24-dnd-minimal 3
# Arrange the minimal home: long-press empty space, drag the first name down two places, Done.
quiet_dock() {
  adb shell "run-as $PKG cat files/launcher.json" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(",".join(next(m for m in d["modes"] if m["trigger"] == "DND")["dock"]))'
}
adb shell input swipe $((W / 2)) $((H * 42 / 100)) $((W / 2)) $((H * 42 / 100)) 1000
sleep 1
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb shell cat /sdcard/ui.xml > ui.xml
shoot 24b-minimal-arranging 0
ROWS=$(python3 - <<'PY'
import xml.etree.ElementTree as ET, re
ys = []
for n in ET.parse("ui.xml").iter("node"):
    if (n.get("content-desc") or "").startswith("Remove "):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        ys.append((y1 + y2) // 2)
print(" ".join(map(str, sorted(ys))))
PY
)
set -- $ROWS
if [ $# -lt 3 ]; then
  shoot minimal-arrange-failed 0
  echo "Expected at least three names while arranging Quiet, got: $ROWS"
  exit 1
fi
BEFORE=$(quiet_dock)
adb shell input swipe $((W * 30 / 100)) "$1" $((W * 30 / 100)) $(($3 + 20)) 900
sleep 2
AFTER=$(quiet_dock)
shoot 24c-minimal-reordered 0
python3 - "$BEFORE" "$AFTER" <<'PY'
import sys
before, after = (a.split(",") for a in sys.argv[1:3])
expected = before[1:3] + before[:1] + before[3:]
assert after == expected, f"before {before}, after {after}"
PY
if [ "$?" -ne 0 ]; then exit 1; fi
tap_text "Done" exact || exit 1
sleep 1
adb shell input swipe $((W / 2)) $((H * 60 / 100)) $((W / 2)) $((H * 25 / 100)) 400
shoot 25-minimal-drawer 3
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell cmd notification set_dnd off
shoot 26a-dnd-off-morphing 0
shoot 26-dnd-off 3
if ! has_desc "What you missed"; then echo "Expected the What you missed card after Do Not Disturb"; exit 1; fi
grep -q 'content-desc="Shell, 2"' ui.xml || { echo "Expected two notifications from Shell on the card"; exit 1; }
tap_text "Dismiss" exact || exit 1
sleep 1
if has_desc "What you missed"; then echo "Dismiss should hide the card"; exit 1; fi
adb shell cmd notification unpost -i missed-1 > /dev/null 2>&1 || true

adb logcat -d -t 400 | grep -E "AndroidRuntime|FATAL|LauncherWidgets|ActivityTaskManager.*(launcher|deskclock)" > "$OUT/logcat.txt" || true
