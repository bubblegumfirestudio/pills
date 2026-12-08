#!/usr/bin/env bash
# Runs the beta acceptance checks on a running emulator and reports results as GitHub annotations.
set -u
PKG=com.daydose.app.debug
TEST_PKG=$PKG.test
RUNNER=$TEST_PKG/androidx.test.runner.AndroidJUnitRunner
LOG="${RUNNER_TEMP:-/tmp}/emulator.log"
status=0

note() { echo "::notice title=$1::$2"; }
fail() { echo "::error title=$1::$2"; status=1; }

adb install -r -t app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1 || fail "Install" "Debug APK didn't install"
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >>"$LOG" 2>&1 || fail "Install" "Test APK didn't install"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow
# Launch once so Android takes the app out of the "never opened" state that blocks boot broadcasts.
adb shell am start -W -n $PKG/com.daydose.app.MainActivity >>"$LOG" 2>&1
sleep 3

# 1. Acceptance tests (everything except the reboot setup).
out=$(adb shell am instrument -w -r -e notClass com.daydose.app.RebootSetup $RUNNER 2>&1)
echo "$out" >>"$LOG"
failed=$(echo "$out" | tr -d '\r' | awk '/INSTRUMENTATION_STATUS: test=/{t=substr($0, index($0,"=")+1)} /INSTRUMENTATION_STATUS_CODE: -2/{print t}' | tr '\n' ' ')
passed=$(echo "$out" | grep -c "INSTRUMENTATION_STATUS_CODE: 0")
# Label scan results from LabelScanTest, so the text the on-device reader found can be checked.
echo "$out" | tr -d '\r' | grep "INSTRUMENTATION_STATUS: ocr_" | sort -u | while read -r line; do
  kv=${line#INSTRUMENTATION_STATUS: ocr_}
  note "Label scan - ${kv%%=*}" "$(echo "${kv#*=}" | sed 's/%/%25/g')"
done
if echo "$out" | grep -q "INSTRUMENTATION_CODE: -1" && [ -z "$failed" ] && ! echo "$out" | grep -q "INSTRUMENTATION_FAILED\|Process crashed"; then
  note "Emulator tests" "All acceptance tests passed ($passed tests)"
else
  details=$(echo "$out" | tr -d '\r' | grep -A4 "INSTRUMENTATION_STATUS: stack=\|shortMsg\|longMsg" | head -40 | sed 's/%/%25/g' | awk '{printf "%s%%0A", $0}')
  fail "Emulator tests failed" "Passed $passed. Failing: $failed%0A$details"
fi

# 1b. Studio splash: the logo shows when the app is opened from its icon, then gives way to the app.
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
# force-stop puts the app in Android's "stopped" state, which blocks the boot broadcast the reboot
# check needs. Opening it from the icon again clears that, like the first launch above.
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
  sleep 20
  if adb shell dumpsys alarm | grep -q "$PKG"; then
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

exit $status
