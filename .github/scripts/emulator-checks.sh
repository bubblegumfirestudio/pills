#!/usr/bin/env bash
# Runs the beta acceptance checks on a running emulator and reports results as GitHub annotations.
set -u
PKG=com.daydose.app.debug
TEST_PKG=$PKG.test
RUNNER=$TEST_PKG/androidx.test.runner.AndroidJUnitRunner
LOG="${RUNNER_TEMP:-/tmp}/emulator.log"
QA="${RUNNER_TEMP:-/tmp}/qa"
mkdir -p "$QA"
status=0
# Classes that only run in their own step below, never in the main run.
SPECIAL=com.daydose.app.RebootSetup,com.daydose.app.UpgradeSeed,com.daydose.app.UpgradeVerify,com.daydose.app.RestartPersistenceCheck

# GitHub shows at most 10 notices per step, so notes are collected and posted together at the end.
NOTES="${RUNNER_TEMP:-/tmp}/notes.txt"
: > "$NOTES"
note() { echo "$1: $2" | sed 's/%0A/ | /g' >> "$NOTES"; echo "NOTE $1: $2"; }
flush_notes() {
  local n=0 chunk=""
  while IFS= read -r line; do
    chunk="$chunk$(echo "$line" | sed 's/%/%25/g')%0A"; n=$((n+1))
    if [ $n -ge 4 ]; then echo "::notice title=Emulator results::$chunk"; chunk=""; n=0; fi
  done < "$NOTES"
  [ -n "$chunk" ] && echo "::notice title=Emulator results::$chunk"
}
fail() { echo "::error title=$1::$2"; status=1; }
enc() { sed 's/%/%25/g' | awk '{printf "%s%%0A", $0}'; }
# Runs one instrumentation class and prints its output. Returns 0 only if it passed.
run_class() {
  local out
  out=$(adb shell am instrument -w -r -e class "$1" $RUNNER 2>&1)
  echo "$out" >>"$LOG"
  echo "$out" | tr -d '\r' | grep "INSTRUMENTATION_STATUS: ocr_" | sort -u | while read -r line; do
    kv=${line#INSTRUMENTATION_STATUS: ocr_}
    note "Check - ${kv%%=*}" "$(echo "${kv#*=}" | sed 's/%/%25/g')"
  done
  if echo "$out" | grep -q "OK (1 test)"; then return 0; fi
  echo "$out" | tr -d '\r' | grep -A6 "INSTRUMENTATION_STATUS: stack=\|shortMsg\|longMsg" | head -20 > "${RUNNER_TEMP:-/tmp}/last_fail.txt"
  return 1
}
last_fail() { enc < "${RUNNER_TEMP:-/tmp}/last_fail.txt"; }

adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >>"$LOG" 2>&1 || fail "Install" "Test APK didn't install"
# Keep the screen from timing out during the long test run.
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000

# 0. Update from the previous beta: install build 16, add data to it, install this build over it.
OLD="${RUNNER_TEMP:-/tmp}/beta16.apk"
if [ -f "$OLD" ]; then
  adb install -r -t "$OLD" >>"$LOG" 2>&1 || fail "Update check" "Build 16 didn't install"
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
  adb shell am start -W -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
  sleep 8
  if run_class com.daydose.app.UpgradeSeed; then
    adb install -r -t app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1 || fail "Update check" "New build didn't install over build 16"
    sleep 15
    if adb shell dumpsys alarm | grep -q "$PKG"; then
      note "Update check" "Reminders were re-armed right after the update, before the app was opened"
    else
      fail "Update check" "No reminder alarm was armed after updating from build 16"
    fi
    if run_class com.daydose.app.UpgradeVerify; then
      note "Update check" "Updating from build 16 kept the medication, its schedule, Taken/Skipped history and the BP reading"
    else
      fail "Update check" "Data check after updating from build 16 failed%0A$(last_fail)"
    fi
  else
    fail "Update check" "Couldn't add test data to build 16%0A$(last_fail)"
  fi
else
  note "Update check" "Skipped: build 16 wasn't available"
fi

# Fresh-install path for the rest (the update above left data behind, so start clean).
adb uninstall $PKG >>"$LOG" 2>&1
adb install -r -t app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1 || fail "Install" "Debug APK didn't install"
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >>"$LOG" 2>&1 || fail "Install" "Test APK didn't install"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow
# Launch once so Android takes the app out of the "never opened" state that blocks boot broadcasts.
adb shell am start -W -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
sleep 3

adb logcat -c -b all 2>/dev/null
# 1. Acceptance tests (everything except the reboot setup).
out=$(adb shell am instrument -w -r -e notClass $SPECIAL $RUNNER 2>&1)
echo "$out" >>"$LOG"
# Google Play services on the emulator image sometimes restarts itself, and Android then kills
# every app using one of its providers, the test run included. That is the emulator, not the app,
# so the whole run is repeated once in that case and the reason is reported.
if echo "$out" | grep -q "Process crashed" && adb logcat -d 2>/dev/null | grep -q "depends on provider com.google.android.gms"; then
  note "Emulator tests" "Google Play services restarted on the emulator and took the test run with it, so the run was repeated once"
  sleep 20
  adb logcat -c -b all 2>/dev/null
  out=$(adb shell am instrument -w -r -e notClass $SPECIAL $RUNNER 2>&1)
  echo "$out" >>"$LOG"
fi
failed=$(echo "$out" | tr -d '\r' | awk '/INSTRUMENTATION_STATUS: test=/{t=substr($0, index($0,"=")+1)} /INSTRUMENTATION_STATUS_CODE: -2/{print t}' | tr '\n' ' ')
passed=$(echo "$out" | grep -c "INSTRUMENTATION_STATUS_CODE: 0")
# Label scan results from LabelScanTest, so the text the on-device reader found can be checked.
echo "$out" | tr -d '\r' | grep "INSTRUMENTATION_STATUS: ocr_" | sort -u | while read -r line; do
  kv=${line#INSTRUMENTATION_STATUS: ocr_}
  note "Check - ${kv%%=*}" "$(echo "${kv#*=}" | sed 's/%/%25/g')"
done
if echo "$out" | grep -q "INSTRUMENTATION_CODE: -1" && [ -z "$failed" ] && ! echo "$out" | grep -q "INSTRUMENTATION_FAILED\|Process crashed"; then
  note "Emulator tests" "All acceptance tests passed ($passed tests)"
else
  details=$(echo "$out" | tr -d '\r' | grep -A4 "INSTRUMENTATION_STATUS: stack=\|shortMsg\|longMsg" | head -40 | sed 's/%/%25/g' | awk '{printf "%s%%0A", $0}')
  crash=$( (adb logcat -d -b crash 2>/dev/null | grep -A25 "FATAL EXCEPTION" | head -30; adb logcat -d 2>/dev/null | grep -E "AndroidRuntime|TestRunner|Instrumentation|daydose|ActivityManager: (Process|Killing|Force)" | tail -30; echo "$out" | tr -d '\r' | head -15) | cut -c1-220 | enc)
  fail "Emulator tests failed" "Passed $passed. Failing: $failed%0A$details%0ACrash log:%0A$crash"
fi

# 1a. Directions and Dose edits from the scan test survive a restart (a new app process).
adb shell am force-stop $PKG
if run_class com.daydose.app.RestartPersistenceCheck; then
  note "Scan edits" "Edited Directions and Dose were still there after the app restarted"
else
  fail "Scan edits" "Edits weren't there after a restart%0A$(last_fail)"
fi
# Screenshots from ScreenTourTest, for the QA release.
adb exec-out run-as $PKG tar -C files -cf - qa-shots 2>/dev/null | tar -C "$QA" -xf - 2>/dev/null
note "Screenshots" "$(ls "$QA/qa-shots" 2>/dev/null | wc -l) screenshots collected"

# force-stop leaves the app in Android's "stopped" state, which blocks the boot broadcast the
# reboot check needs. Opening it from the icon clears that.
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
sleep 3
adb shell input keyevent KEYCODE_HOME

# Let the screen sleep normally again, so the locked-screen check below is real.
adb shell svc power stayon false

# 2. Reboot: arm a dose reminder, restart the phone, and wait for it to fire.
out=$(adb shell am instrument -w -r -e class com.daydose.app.RebootSetup $RUNNER 2>&1)
echo "$out" >>"$LOG"
if ! echo "$out" | grep -q "OK (1 test)"; then
  fail "Reboot setup" "Couldn't arm the reminder before reboot"
else
  adb reboot
  adb wait-for-device
  for i in $(seq 1 90); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
    sleep 2
  done
  adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
  # Android can take a while to deliver the boot broadcast on a busy emulator, so look for up to 2 minutes.
  armed=0
  for i in $(seq 1 24); do
    if adb shell dumpsys alarm | grep -q "$PKG"; then armed=1; break; fi
    sleep 5
  done
  if [ $armed = 1 ]; then
    note "Reboot" "Reminder alarm is armed again after the reboot"
  else
    fail "Reboot" "No Daydose alarm found after the reboot"
  fi
  # Lock the screen and wait for the dose notification (it's due about 5 minutes after setup).
  adb shell input keyevent KEYCODE_SLEEP
  found=0
  for i in $(seq 1 60); do
    if adb shell dumpsys notification --noredact | grep -q "Time for your"; then found=1; break; fi
    sleep 10
  done
  if [ $found = 1 ]; then
    note "Reboot" "Dose reminder set before the reboot fired afterward, with the screen locked"
  else
    fail "Reboot" "Dose reminder set before the reboot didn't fire within 10 minutes"
  fi
fi

# 3. Studio splash: the logo shows when the app is opened from its icon, then gives way to the app.
# Opening it another way (a reminder or a link) never shows it. Screenshots are saved first and
# measured afterwards, so a slow emulator can't make the check miss the 1.2 second logo.
SHOTS="${RUNNER_TEMP:-/tmp}/splash"; mkdir -p "$SHOTS"
share() { python3 .github/scripts/splash_share.py "$1" 2>/dev/null || echo 0; }
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard; adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am force-stop $PKG
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
for i in 1 2 3 4 5 6; do adb exec-out screencap -p > "$SHOTS/open_$i.png"; done
focus=$(adb shell dumpsys window | tr -d '\r' | grep -m1 "mCurrentFocus" | sed 's/.*{//; s/}.*//')
sleep 5
adb exec-out screencap -p > "$SHOTS/later.png"
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
sleep 1
adb exec-out screencap -p > "$SHOTS/other.png"
# force-stop leaves the app in Android's "stopped" state. Opening it from the icon clears that.
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
sleep 3
adb shell input keyevent KEYCODE_HOME
adb shell svc power stayon false
first=0
for f in "$SHOTS"/open_*.png; do v=$(share "$f"); [ "$v" -gt "$first" ] && first=$v; done
later=$(share "$SHOTS/later.png")
other=$(share "$SHOTS/other.png")
if [ "$first" -ge 50 ] && [ "$later" -le 10 ] && [ "$other" -le 10 ]; then
  note "Splash" "Logo screen filled ${first}% of the screen on opening from the icon, ${later}% after 5 seconds, ${other}% when opened another way"
else
  fail "Splash" "Logo screen share: ${first}% on opening from the icon (want 50+), ${later}% after 5 seconds (want 10 or less), ${other}% when opened another way (want 10 or less). Window in front: ${focus}"
fi


# 4. The shrunk release build (R8, debug-signed only for this check): opens without crashing,
# the tour can be skipped, and a test banner loads on the Meds tab.
REL=app/build/outputs/apk/release/app-release.apk
RPKG=com.daydose.app
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml > "${RUNNER_TEMP:-/tmp}/ui.xml" 2>/dev/null
  local xy
  xy=$(python3 - "$1" "${RUNNER_TEMP:-/tmp}/ui.xml" <<'PY'
import re, sys
want, path = sys.argv[1], sys.argv[2]
xml = open(path, errors="ignore").read()
for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
    if m.group(1) == want:
        x1, y1, x2, y2 = map(int, m.groups()[1:])
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
  [ -n "$xy" ] && adb shell input tap $xy && return 0
  return 1
}
if [ -f "$REL" ]; then
  adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
  adb install -r "$REL" >>"$LOG" 2>&1 || fail "Release build" "Release APK didn't install"
  adb shell pm grant $RPKG android.permission.POST_NOTIFICATIONS
  adb logcat -c
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $RPKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
  sleep 8
  adb exec-out screencap -p > "$QA/release_setup.png"
  # The mascot setup keeps moving, which can stop uiautomator from reading the screen; Back leaves it too.
  tap_text "Skip" || { adb shell input keyevent KEYCODE_BACK; note "Release build" "Setup Skip button not found, used Back instead"; }
  sleep 3
  adb exec-out screencap -p > "$QA/release_today.png"
  tap_text "Meds" || fail "Release build" "Couldn't find the Meds tab"
  for i in $(seq 1 20); do
    adb logcat -d -s DaydoseAds:I | grep -q "banner" && break
    sleep 2
  done
  adb exec-out screencap -p > "$QA/release_meds.png"
  ads=$(adb logcat -d -s DaydoseAds:I | grep "banner" | tail -1 | sed 's/.*DaydoseAds: //')
  crash=$(adb logcat -d -b crash 2>/dev/null | grep -A3 "FATAL EXCEPTION" | head -8)
  if [ -n "$crash" ] || [ -z "$(adb shell pidof $RPKG | tr -d '\r')" ]; then
    fail "Release build" "Release build crashed or closed:%0A$(echo "$crash" | enc)"
  else
    note "Release build" "Shrunk release build opened, setup skipped, Meds tab shown, no crash"
  fi
  case "$ads" in
    *loaded*) note "Ads (test mode)" "Test banner loaded on the Meds tab in the release build" ;;
    "") note "Ads (test mode)" "No banner result logged within 40 s in the release build (consent or network)" ;;
    *) note "Ads (test mode)" "Release build banner: $ads" ;;
  esac
else
  fail "Release build" "No release APK was built"
fi

flush_notes
exit $status
