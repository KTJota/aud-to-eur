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
card() { # opens it and waits until it can be used, however slow the emulator is
  open
  for _ in $(seq 15); do [ "$(focused) $(keyboard)" = "1 1" ] && break; sleep 1; done
  sleep 2
}
quit() { adb shell am force-stop $app; adb shell input keyevent HOME; sleep 1; }
allow() { adb shell appops set $app SYSTEM_ALERT_WINDOW allow; }
screen() { adb shell wm size "$1"; adb shell wm density "$2"; sleep 3; }
windows() { adb shell dumpsys window windows | grep -c "Window{.*Currency Converter}:"; }
keyboard() { adb shell dumpsys input_method | grep -c "mInputShown=true"; }
focused() { adb shell dumpsys window | grep "mCurrentFocus" | grep -c "Currency Converter"; }
seen_backs() { adb logcat -d -s CoreBackPreview | grep -c startBackNavigation; }
back() { # as a finger does it: the gesture from the edge, or the button
  local width height mode
  IFS=x read -r width height < <(adb shell wm size | tail -1 | tr -d ' \r' | cut -d: -f2)
  mode=$(adb shell settings get secure navigation_mode | tr -d '\r')
  if [ "$mode" = 2 ]; then
    # A busy emulator misses some: only the ones Android has seen say anything about the app.
    local before speed
    before=$(seen_backs)
    for speed in 150 100 250 400; do
      adb shell input swipe 1 $((height / 2)) $((width / 2)) $((height / 2)) $speed; sleep 1
      [ "$(seen_backs)" -gt "$before" ] && break
      echo "      Android missed the gesture ($speed ms)"
    done
  else adb shell input tap $((width / 5)) $((height * 975 / 1000)); fi
  sleep 2
}
recents() { # the gesture, up from the bottom and holding, or the button
  local width height mode x
  IFS=x read -r width height < <(adb shell wm size | tail -1 | tr -d ' \r' | cut -d: -f2)
  mode=$(adb shell settings get secure navigation_mode | tr -d '\r')
  x=$((width / 2))
  if [ "$mode" = 2 ]; then
    adb shell "input motionevent DOWN $x $((height - 5)); for y in 95 90 85 80 75 70 65 60; do input motionevent MOVE $x \$(($height * \$y / 100)); done; sleep 1; input motionevent MOVE $x $((height * 60 / 100 - 1)); sleep 1; input motionevent UP $x $((height * 60 / 100 - 1))"
  else adb shell input tap $((width * 4 / 5)) $((height * 975 / 1000)); fi
  sleep 3
}
in_front() { adb shell dumpsys activity activities | grep -iE "(topResumed|mResumed)Activity" | grep -ciE "$1" | sed 's/[2-9]/1/'; }
tap() { # the first thing on screen with that text
  adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1
  local at
  at=$(adb shell cat /sdcard/screen.xml | tr '>' '\n' | grep -m1 -iE "(text|content-desc)=\"$1\"" |
    sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
  [ -n "$at" ] || { echo "      not on screen: $1"; return 1; }
  set -- $at
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); sleep 2
}
on_screen() {
  adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1
  adb shell cat /sdcard/screen.xml | grep -c "=\"$1\""
}
expect() { # what, wanted, got
  if [ "$2" = "$3" ]; then echo "ok    $1"; else echo "FAIL  $1: wanted $2, got $3"; failures=$((failures + 1)); fi
}

adb install -r "$apk" > /dev/null
adb shell settings put secure show_ime_with_hard_keyboard 1
# A slow emulator's own apps stop responding, and that notice covers everything. Ours is looked for at the end.
adb shell settings put global hide_error_dialogs 1
adb logcat -c

open; picture 01-first-time 3
expect "first time: setup, no card" 0 "$(windows)"
quit; allow

card; picture 02-open
[ "$(adb shell settings get secure navigation_mode | tr -d '\r')" = 2 ] && edges=2 || edges=0
expect "the back gesture has its edges from the first time" "$edges" "$(adb shell dumpsys window windows | grep -c "Window #.*Back edge")"
expect "opens over the home screen" 1 "$(windows)"
expect "ready to type" "1 1" "$(focused) $(keyboard)"
adb shell input text 1234.5; picture 03-typed
adb shell input keyevent BACK; sleep 1
expect "the back key closes it" 0 "$(windows)"
card; expect "opens again" "1 1" "$(focused) $(keyboard)"
back; picture 04-back
expect "back closes it, keyboard and all" "0 0" "$(windows) $(keyboard)"
card; tap "Hide keyboard"; expect "the keyboard hides" "1 0" "$(windows) $(keyboard)"
back; expect "back closes it without the keyboard" 0 "$(windows)"
for turn in 1 2 3; do
  card; tap EUR; back
  expect "back leaves the list ($turn)" "1 0" "$(windows) $(on_screen "Search currency or country")"
  back; picture "04-back-after-list-$turn"; expect "and then closes ($turn)" 0 "$(windows)"
  quit
done
card; tap EUR; tap "Search currency or country"; back
expect "back leaves the search at the first go" "1 0" "$(windows) $(on_screen "Search currency or country")"
back; expect "and then closes" 0 "$(windows)"
quit
# Not over Settings: since Android 12 it hides every floating window.
adb shell am start -W -a android.intent.action.DIAL > /dev/null; sleep 2
card; expect "opens over an app" "1 1" "$(in_front dialer) $(windows)"
recents; picture 04-recents
expect "recent apps show, with the card and without its keyboard" "1 1 0" "$(in_front 'launcher|recents') $(windows) $(keyboard)"
adb shell input tap 540 1300; picture 04-from-recents 3
expect "and one can be opened from there" 1 "$(in_front dialer)"
back; expect "back still closes the card" 0 "$(windows)"
adb shell input keyevent HOME; sleep 1

card; adb shell input swipe 200 200 900 200 200; picture 04-after-swipe 3
expect "a sideways swipe closes it" 0 "$(windows)"

card; adb shell input text 100
tap EUR; picture 05-currencies
tap "Search currency or country"; adb shell input text thai; picture 05-search
tap THB; picture 05-baht
expect "converts to baht" 1 "$(adb shell uiautomator dump /sdcard/screen.xml > /dev/null; adb shell cat /sdcard/screen.xml | grep -c 'AUD = .*THB')"
quit

adb shell am start -W -n $app/.SetupActivity > /dev/null; sleep 2
if tap "Add widget"; then
  picture 05-pin-widget 2
  tap "Add automatically" || tap "Add to home screen"
  adb shell input keyevent HOME; picture 05-widget 4
  expect "the widget is on the home screen" 1 "$(adb shell dumpsys appwidget | grep -A 200 '^Widgets' | grep -m1 -c 'ConverterWidget')"
  tap "1 AUD =" && sleep 5
  expect "the widget opens the card" 1 "$(windows)"
  quit
fi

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
quit; card
screen 2400x1080 420; picture 07-on-its-side 3
expect "survives a change of shape, still typing" "1 1" "$(focused) $(keyboard)"
quit
adb shell cmd uimode night no

for size in "320 960x1704" "390 1170x2532"; do
  set -- $size
  screen "$2" 480
  card; adb shell input text 123456789; picture "08-at-$1"
  quit
done
screen 1920x1200 240; card; adb shell input text 100; picture 09-tablet; quit
adb shell wm size reset; adb shell wm density reset; sleep 3

adb shell svc wifi disable; adb shell svc data disable; sleep 2; adb shell pm clear $app > /dev/null; allow
card; adb shell input text 100; picture 10-offline 5
adb shell svc wifi enable; adb shell svc data enable; quit

adb logcat -d > "$out/log.txt"
crashes=$(adb logcat -d -b crash | grep -A 12 "Process: $app")
expect "crashes" "" "$crashes"
expect "stops responding" "" "$(adb logcat -d | grep "ANR in $app")"
exit "$failures"
