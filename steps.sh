X=(163 414 666 917); Y=(807 1116 1342 1652 1962)
two112() { tap 540 1663 .3; tap 325 1663 .3; tap 325 1663 .3; tap 540 1663 1; }
menu() { adb shell input swipe 1000 2330 1000 2000 200; sleep 1.5; two112; }
mod() { tap ${X[$(($1 % 4))]} ${Y[$(($1 / 4))]} 1; }
back() { adb shell input keyevent BACK; sleep 1; }
adb shell am start -W -n $P/.MainActivity; sleep 2; tap 787 2255; shot 02-mods-off
adb shell settings put secure enabled_accessibility_services $P/$P.ModService
adb shell settings put secure accessibility_enabled 1
sleep 4; adb shell input keyevent HOME; sleep 2
adb shell input swipe 1000 2330 1000 2000 200; sleep 1.5; tap 325 1663 .3; tap 325 1663 .3; tap 325 1663 .3; tap 325 1663 .1; shot 04-wrong .6
two112; shot 05-grid
mod 0; shot 10-gravity 5; tap 540 2280 2; echo "OPENED $(adb shell dumpsys window | grep mCurrentFocus)"; adb shell input keyevent HOME; sleep 1
menu; mod 1; shot 11-float 3; tap 540 189
menu; mod 2; shot 12-hole 3; tap 540 189
menu; mod 3; shot 13-balls 5; tap 540 189; shot 13b-stopped
i=4; for n in snow matrix fireworks edge bugs crack warm dim; do menu; mod $i; back; shot $((10+i))-$n 3; menu; mod $i; back; i=$((i+1)); done
menu; mod 12; back; shot 22-flip 3; echo "ROT $(adb shell dumpsys window displays | grep -m1 -o 'mCurrentRotation=[A-Z_0-9]*\|rotation=[0-9]')"
adb shell settings put secure enabled_accessibility_services null; sleep 3
adb shell settings put secure enabled_accessibility_services $P/$P.ModService; sleep 3; echo "ROT $(adb shell dumpsys window displays | grep -m1 -o 'mCurrentRotation=[A-Z_0-9]*\|rotation=[0-9]')"
menu; mod 13; mod 17; mod 18; mod 16; shot 23-tools-on; mod 15; mod 15; shot 24-wallpaper 5; back; shot 25-wall-home
echo "AWAKE $(adb shell dumpsys window | grep -m1 -i mHoldScreenWindow)"
menu; mod 14; shot 26-bigtext 3; echo "FONT $(adb shell settings get system font_scale)"
adb shell settings put system font_scale 1.0; back; back
menu; mod 14; shot 26b; echo "FONT $(adb shell settings get system font_scale)"; back
menu; mod 19; shot 27-screenshot 4; echo "PNG $(adb shell ls /sdcard/Pictures/Screenshots)"
adb shell am start -W -n $P/.MainActivity; shot 30-tab; adb shell input swipe 540 1800 540 600 300; shot 31-tab-low
tap 270 2255; tap 400 1150 2; tap 400 420 3; shot 32-files; back; back
tap 400 1530 5; shot 33-apps; back
tap 400 1720 2; tap 400 600 4; shot 34-settings; back; back
tap 400 1905 2; adb shell input text "id"; adb shell input keyevent BACK; sleep 1; shot 35-term
