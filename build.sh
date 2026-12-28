#!/bin/bash
# Builds PhoneControl.apk with the Android SDK (platform 35, build-tools 35.0.0) and a JDK.
set -euo pipefail
cd "$(dirname "$0")"
BT="$ANDROID_HOME/build-tools/35.0.0"
JAR="$ANDROID_HOME/platforms/android-35/android.jar"
rm -rf out && mkdir -p out/classes out/dex
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link out/res.zip -I "$JAR" --manifest AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 2 --version-name 2.0 -o out/base.apk
javac --release 8 -Xlint:-options -encoding UTF-8 -classpath "$JAR" -d out/classes src/com/phonecontrol/app/*.java
"$BT/d8" --release --min-api 26 --lib "$JAR" --output out/dex $(find out/classes -name '*.class')
(cd out/dex && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f 4 out/base.apk out/aligned.apk
[ -f key.jks ] || keytool -genkeypair -keystore key.jks -storepass android -keypass android \
  -alias app -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Phone Control"
"$BT/apksigner" sign --ks key.jks --ks-pass pass:android --out PhoneControl.apk out/aligned.apk
"$BT/apksigner" verify PhoneControl.apk
echo "Built PhoneControl.apk"
