#!/usr/bin/env bash
# Walks through the app on the connected phone or emulator and fails if it crashes or a
# card is not where it should be. It clears the app's data: use an emulator.
#   scripts/check-on-device.sh <apk> <folder for the pictures>
set -uo pipefail
adb() { timeout 60 "$(type -P adb)" "$@"; }
apk=$1 out=$2 app=com.example.audeur failures=0
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
mkdir -p "$out"

picture() { sleep "${2:-1.5}"; adb exec-out screencap -p > "$out/$1.png"; }
open() { adb shell am start -W -n $app/.StartActivity > /dev/null; }
quit() { adb shell am force-stop $app; adb shell input keyevent HOME; sleep 1; }
allow() { adb shell appops set $app SYSTEM_ALERT_WINDOW allow; }
screen() { adb shell wm size "$1"; adb shell wm density "$2"; sleep 3; }
windows() { adb shell dumpsys window windows | grep -c "Window{.*AUD → EUR}:"; }
keyboard() { adb shell dumpsys input_method | grep -c "mInputShown=true"; }
focused() { adb shell dumpsys window | grep "mCurrentFocus" | grep -c "AUD → EUR"; }
expect() { # what, wanted, got
  if [ "$2" = "$3" ]; then echo "ok    $1"; else echo "FAIL  $1: wanted $2, got $3"; failures=$((failures + 1)); fi
}

adb install -r "$apk" > /dev/null
adb shell settings put secure show_ime_with_hard_keyboard 1
adb logcat -c

open; picture 01-first-time 3
expect "first time: setup, no card" 0 "$(windows)"
quit; allow

open; picture 02-open 5
expect "opens over the home screen" 1 "$(windows)"
expect "ready to type" "1 1" "$(focused) $(keyboard)"
adb shell input text 1234.5; picture 03-typed
adb shell input keyevent BACK; picture 04-back-once
expect "back only hides the keyboard" 1 "$(windows)"
adb shell input keyevent BACK; sleep 1
expect "back again closes it" 0 "$(windows)"
open; sleep 3; adb shell input swipe 200 200 900 200 200; sleep 2
expect "a sideways swipe closes it" 0 "$(windows)"

if [ "$api" -ge 33 ]; then
  adb shell cmd statusbar add-tile $app/.ConverterTile; sleep 2
  adb shell cmd statusbar expand-settings; sleep 2
  adb shell cmd statusbar click-tile $app/.ConverterTile; picture 05-from-quick-settings 5
  expect "opens from Quick Settings, which folds" "1 1" "$(focused) $(keyboard)"
  picture 05-later 4
  adb shell cmd uimode night yes; picture 06-dark 3
  picture 06-dark-later 4
  expect "survives turning dark" 1 "$(windows)"
fi
quit; open; sleep 3
screen 2400x1080 420; picture 07-on-its-side 3
expect "survives a change of shape, still typing" "1 1" "$(focused) $(keyboard)"
quit
adb shell cmd uimode night no

for size in "320 960x1704" "390 1170x2532"; do
  set -- $size
  screen "$2" 480
  open; sleep 3; adb shell input text 123456789; picture "08-at-$1"
  quit
done
screen 1920x1200 240; open; sleep 3; adb shell input text 100; picture 09-tablet; quit
adb shell wm size reset; adb shell wm density reset; sleep 3

adb shell svc wifi disable; adb shell svc data disable; sleep 2; adb shell pm clear $app > /dev/null; allow
open; sleep 4; adb shell input text 100; picture 10-offline 5
adb shell svc wifi enable; adb shell svc data enable; quit

crashes=$(adb logcat -d -b crash | grep -A 12 "Process: $app")
expect "crashes" "" "$crashes"
exit "$failures"
