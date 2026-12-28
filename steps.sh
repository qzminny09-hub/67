adb shell am start -W -n $P/.MainActivity; shot 01-tools 3
tap 780 2170; shot 02-mods-off
adb shell settings put secure enabled_accessibility_services $P/$P.ModService
adb shell settings put secure accessibility_enabled 1
sleep 4; adb shell input keyevent HOME; shot 03-button 3
adb shell dumpsys window windows | grep -A12 "ModS\|$P" | grep -E "Window #|frame|mAttrs" | head -20
adb shell input swipe 1015 2330 1015 2000 200; shot 04-pad
