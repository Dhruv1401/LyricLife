#!/usr/bin/env bash
# Builds LyricMotion.apk without Gradle or Android Studio:
#   aapt2 (resources) -> javac -> d8 (dex) -> zipalign -> apksigner
#
# Requirements:
#   - JDK 17 on PATH (javac, keytool)
#   - Android SDK with platforms/android-34 and build-tools/34.0.0
#     set ANDROID_HOME (or ANDROID_SDK_ROOT) to it
#   - zip
#
# Usage:  tools/build_apk.sh            (debug-signed with the bundled keystore)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"
APP="$ROOT/app/src/main"
OUT="$ROOT/build"
PKG="com.dhruv.lyricmotion"
KS="$ROOT/keystore/lyricmotion.keystore"
KS_PASS="lyricmotion"
VERSION_CODE="${VERSION_CODE:-12}"
VERSION_NAME="${VERSION_NAME:-10.0}"

for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLATFORM"; do
  [ -e "$f" ] || { echo "Missing $f — install SDK platform 34 and build-tools 34.0.0, or set ANDROID_HOME"; exit 1; }
done
command -v javac >/dev/null || { echo "javac not on PATH (need JDK 17)"; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# The source manifest has no package attribute (Android Studio / AGP 8 wants it in build.gradle),
# so add it here for aapt2.
sed "s|<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">|<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"$PKG\">|" \
  "$APP/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"

echo "[1/5] aapt2 compile + link"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLATFORM" --manifest "$OUT/AndroidManifest.xml" \
  -R "$OUT/res.zip" -A "$APP/assets" --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --auto-add-overlay

echo "[2/5] javac"
find "$APP/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$PLATFORM:$BT/core-lambda-stubs.jar" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[3/5] d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" -JXmx900m --release --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" @"$OUT/classes.txt"

echo "[4/5] package + align"
(cd "$OUT/dex" && zip -q -u "$OUT/base.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "[5/5] sign"
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -alias lyricmotion -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" -dname "CN=LyricMotion, O=Dhruv Jadav, C=IN"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/LyricMotion.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/LyricMotion.apk" | head -3

echo "Built: $OUT/LyricMotion.apk ($(du -h "$OUT/LyricMotion.apk" | cut -f1))"
