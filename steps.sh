X=(163 414 666 917); Y=(807 1116 1342 1652 1962)
two112() { tap 540 1663 .3; tap 325 1663 .3; tap 325 1663 .3; tap 540 1663 1; }
menu() { adb shell input swipe 1000 2330 1000 2000 200; sleep 1.5; two112; }
mod() { tap ${X[$(($1 % 4))]} ${Y[$(($1 / 4))]} 1; }
back() { adb shell input keyevent BACK; sleep 1; }
top() { adb shell dumpsys activity activities | grep -m1 topResumedActivity; }
keep() { adb shell dumpsys window windows | grep -c 'KEEP_SCREEN_ON'; }
adb shell settings put secure enabled_accessibility_services $P/$P.ModService
adb shell settings put secure accessibility_enabled 1
sleep 4; adb shell input keyevent HOME; sleep 2
echo "BEFORE $(top)"; menu; mod 0; sleep 6; tap 540 2280 3; echo "OPENED $(top)"; shot 40-opened; adb shell input keyevent HOME; sleep 1
echo "KEEP0 $(keep)"; menu; mod 18; mod 17; mod 4; mod 8; shot 41-many; echo "KEEP1 $(keep)"; back; shot 42-back
menu; tap 540 2169; shot 43-alloff; echo "KEEP2 $(keep)"; back
menu; mod 16; back; adb logcat -c
for k in 1 2; do adb emu sensor set acceleration 30:9:0; sleep .3; adb emu sensor set acceleration 0:9.8:0; sleep .3; done; sleep 1
echo "TORCH $(adb logcat -d | grep -i torch | tail -3)"; shot 44-torch 0; menu; tap 540 2169; back
menu; mod 13; back; adb emu rotate; shot 45-rotated 4; echo "ROT $(adb shell dumpsys window displays | grep -m1 -o 'mCurrentRotation=[A-Z_0-9]*')"
adb emu rotate; adb emu rotate; adb emu rotate; sleep 3; menu; tap 540 2169; back
adb shell am start -W -n $P/.MainActivity; sleep 2; tap 787 2255 2; shot 46-tab-locked
tap 540 697 .3; tap 325 697 .3; tap 325 697 .3; tap 540 697 2; shot 47-tab-open; tap 280 2255 1
tap 400 1905 2; tap 540 300 1; adb shell input text "id"; back; shot 48-term; 
adb shell input keyevent HOME
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural; sleep 5
adb shell settings put secure enabled_accessibility_services null; sleep 2
adb shell settings put secure enabled_accessibility_services $P/$P.ModService; sleep 3; shot 49-gesture
adb shell input swipe 1000 2270 1000 1950 200; shot 50-gesture-menu
