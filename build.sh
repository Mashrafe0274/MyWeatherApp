#!/usr/bin/env bash
# Build My Weather App APK without Gradle.
# Needs: JDK 17 + Android SDK platform 34 + build-tools 34.0.0
# Locally they live in tools/ (see README). On GitHub Actions they are preinstalled.
set -euo pipefail
cd "$(dirname "$0")"

if [ -d tools/jdk17 ]; then export JAVA_HOME="$PWD/tools/jdk17"; fi
if [ -d tools/android-sdk ]; then export ANDROID_HOME="$PWD/tools/android-sdk"; fi
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 17}"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
export PATH="$JAVA_HOME/bin:$PATH"

BT="$ANDROID_HOME/build-tools/34.0.0"
PLATFORM="$ANDROID_HOME/platforms/android-34/android.jar"
OUT=build
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== aapt2 compile/link =="
find app/src/main/res -type f > "$OUT/res-files.txt"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" \
  -I "$PLATFORM" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  "$OUT/res.zip"

echo "== javac =="
find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 11 -target 11 \
  -classpath "$PLATFORM" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8 =="
"$BT/d8" --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "== package =="
cd "$OUT"
cp unsigned.apk app.apk
zip -q app.apk -j dex/classes.dex
cd ..

echo "== sign (debug keystore, created once and kept) =="
KS=debug.keystore
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias androiddebugkey \
    -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=My Weather App,C=BD"
fi
"$BT/zipalign" -f 4 "$OUT/app.apk" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out MyWeatherApp.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose MyWeatherApp.apk | head -5
ls -lh MyWeatherApp.apk
echo "APK: $PWD/MyWeatherApp.apk"
