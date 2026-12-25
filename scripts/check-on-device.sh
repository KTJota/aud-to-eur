#!/usr/bin/env bash
# Walks through the app on the connected phone or emulator and fails if it crashes or does not
# say what it should. It clears the app's data: use an emulator.
#   scripts/check-on-device.sh <apk> <folder for the pictures>
set -uo pipefail
adb() { timeout 60 "$(type -P adb)" "$@"; }
apk=$1 out=$2 app=com.example.audeur failures=0
mkdir -p "$out"

picture() { sleep "${2:-1.5}"; adb exec-out screencap -p > "$out/$1.png"; }
open() { adb shell am start -W -n $app/.MainActivity > /dev/null; sleep 2; }
quit() { adb shell am force-stop $app; adb shell input keyevent HOME; sleep 1; }
screen() { adb shell wm size "$1"; adb shell wm density "$2"; sleep 3; }
in_front() { adb shell dumpsys activity activities | grep -iE "(topResumed|mResumed)Activity" | grep -c "$app"; }
look() { adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1; adb shell cat /sdcard/screen.xml | tr '>' '\n'; }
text() { # what the view with that id says
  look | grep -m1 "resource-id=\"$app:id/$1\"" | sed -E 's/.* text="([^"]*)".*/\1/'
}
tap() { # the first thing on screen with that text or description
  local at
  at=$(look | grep -m1 -iE "(text|content-desc)=\"$1\"" |
    sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
  [ -n "$at" ] || { echo "      not on screen: $1"; return 1; }
  set -- $at
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); sleep 1
}
expect() { # what, wanted, got
  if [ "$2" = "$3" ]; then echo "ok    $1"; else echo "FAIL  $1: wanted «$2», got «$3»"; failures=$((failures + 1)); fi
}

adb install -r "$apk" > /dev/null
# A slow emulator's own apps stop responding, and that notice covers everything. Ours is looked for at the end.
adb shell settings put global hide_error_dialogs 1
adb shell input keyevent HOME; sleep 5
if look | grep -q "t responding"; then tap Wait || tap "Close app"; sleep 3; fi
adb logcat -c

open; picture 01-first-time 4
expect "opens straight on the converter" "1 AUD" "$(in_front) $(text topCode)"
expect "with a rate" 1 "$(text rateTxt | grep -c '1 AUD = 0\.[0-9]* EUR')"
for key in 1 2 '\.' 5; do tap "$key"; done
expect "its keys write" "12.5" "$(text topFigure)"
adb shell input text 00; picture 02-typed
expect "a real keyboard too" "12.500" "$(text topFigure)"
adb shell input keyevent BACK; sleep 1
expect "back leaves" 0 "$(in_front)"
open; adb shell input text 100
expect "what was there is replaced" "100" "$(text topFigure)"

tap ".*Euro. Change currency"; picture 03-currencies
tap "Search currency or country"; adb shell input text thai; picture 04-search
tap THB; picture 05-baht
expect "converts to baht" "THB 1" "$(text bottomCode) $(text rateTxt | grep -c 'AUD = .* THB')"
tap ".*Baht. Change currency"; adb shell input keyevent BACK; sleep 1
expect "back leaves the list" "1 THB" "$(in_front) $(text bottomCode)"

if tap "Add widget"; then
  picture 06-pin-widget 2
  tap "Add automatically" || tap "Add to home screen"
  adb shell input keyevent HOME; picture 07-widget 4
  expect "the widget is on the home screen" 1 "$(adb shell dumpsys appwidget | grep -A 200 '^Widgets' | grep -m1 -c 'ConverterWidget')"
  tap "1 AUD ="; sleep 2
  expect "the widget opens the app" 1 "$(in_front)"
fi

picture 08-light
adb shell cmd uimode night yes; picture 08-dark 3
adb shell cmd uimode night no
quit; screen 2400x1080 420; open; picture 09-on-its-side
expect "on its side it keeps the amount" "100" "$(text topFigure)"
quit
for size in "320 960x1704" "390 1170x2532"; do
  set -- $size
  screen "$2" 480; open; adb shell input text 123456789; picture "10-at-$1"; quit
done
adb shell wm size reset; adb shell wm density reset; sleep 3

# From nothing to the first frame, five times: the middle one. Android's own settings, to compare.
opens_in() { # activity
  for _ in 1 2 3 4 5; do
    adb shell am force-stop "${1%%/*}"; adb shell input keyevent HOME; sleep 2
    adb shell am start -W -n "$1" | sed -n 's/TotalTime: //p' | tr -d '\r'
  done | sort -n | sed -n 3p
}
echo "      opens in $(opens_in $app/.MainActivity) ms on this emulator; its settings, in $(opens_in com.android.settings/.Settings)"

adb shell svc wifi disable; adb shell svc data disable; sleep 2; adb shell pm clear $app > /dev/null
open; adb shell input text 100; picture 11-offline 5
expect "offline it says so" "—" "$(text bottomFigure)"
adb shell svc wifi enable; adb shell svc data enable; quit

adb logcat -d > "$out/log.txt"
expect "crashes" "" "$(adb logcat -d -b crash | grep -A 12 "Process: $app")"
expect "stops responding" "" "$(grep "ANR in $app" "$out/log.txt")"
exit "$failures"
