#!/bin/bash
# Installs the APK on an emulated phone, tries the app and saves pictures to shots/.
set -u
P=com.phonecontrol.app; mkdir -p shots
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }
tap() { adb shell input tap "$1" "$2"; sleep "${3:-1}"; }
timeout 120 adb wait-for-device || exit 1; timeout 400 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 3; done'
adb shell wm size; adb shell wm density
adb shell settings put global hide_error_dialogs 1
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
sleep 20
adb install PhoneControl.apk
adb shell appops set $P WRITE_SETTINGS allow; adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb logcat -c
source ./steps.sh
adb logcat -d -b crash > shots/crash.txt; cat shots/crash.txt
adb shell dumpsys accessibility | grep -iE "phonecontrol|button" | head
! grep -q "$P" shots/crash.txt
