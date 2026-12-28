#!/usr/bin/env bash
# Builds LyricLife.apk without Gradle or Android Studio:
#   aapt2 (resources) -> javac -> d8 (dex) -> zipalign -> apksigner
#
# Requirements:
#   - JDK 17 on PATH (javac, keytool)
#   - Android SDK with platforms/android-36 and build-tools/36.0.0
#     set ANDROID_HOME (or ANDROID_SDK_ROOT) to it
#   - zip
#
# Usage:
#   tools/build_apk.sh             for your own phone; signs with keystore/lyriclife.keystore,
#                                  which is made on first use and must be kept: Android only
#                                  installs an update that carries the same key
#   tools/build_apk.sh release     for publishing; never makes a key. Needs
#                                  RELEASE_KEYSTORE (path) and RELEASE_KEYSTORE_PASS,
#                                  and optionally RELEASE_KEY_ALIAS and RELEASE_KEY_PASS
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
BT="$SDK/build-tools/36.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
APP="$ROOT/app/src/main"
OUT="$ROOT/build"
PKG="com.dhruv.lyriclife"
MODE="${1:-local}"
. "$ROOT/version.properties"

if [ "$MODE" = release ]; then
  KS="${RELEASE_KEYSTORE:-}"
  KS_PASS="${RELEASE_KEYSTORE_PASS:-}"
  ALIAS="${RELEASE_KEY_ALIAS:-}"
  KEY_PASS="${RELEASE_KEY_PASS:-$KS_PASS}"
  if [ -z "$KS_PASS" ] || [ ! -s "$KS" ]; then
    echo "No release key. Set RELEASE_KEYSTORE and RELEASE_KEYSTORE_PASS (see docs/RELEASING.md)." >&2
    echo "A release signed with a new key could never be updated on anyone's phone, so this stops here." >&2
    exit 1
  fi
  # The key was made when the app had another name, so the alias in it is not the app's name today.
  # Ask the keystore which private key it holds instead of assuming one.
  if [ -z "$ALIAS" ]; then
    ALIAS="$(keytool -list -keystore "$KS" -storepass "$KS_PASS" 2>/dev/null | awk -F, '/PrivateKeyEntry/ {print $1; exit}')"
  fi
  if [ -z "$ALIAS" ]; then
    echo "The release keystore holds no private key, or the password is wrong." >&2
    exit 1
  fi
else
  KS="$ROOT/keystore/lyriclife.keystore"
  KS_PASS="lyriclife"
  ALIAS="lyriclife"
  KEY_PASS="$KS_PASS"
fi

for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLATFORM"; do
  [ -e "$f" ] || { echo "Missing $f — install SDK platform 36 and build-tools 36.0.0, or set ANDROID_HOME"; exit 1; }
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
  --min-sdk-version 26 --target-sdk-version 36 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --auto-add-overlay

echo "[2/5] javac"
find "$APP/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
# -parameters: without names, the class files of JDK 21 and later crash older versions of d8
javac -parameters -source 8 -target 8 -Xlint:-options -bootclasspath "$PLATFORM:$BT/core-lambda-stubs.jar" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[3/5] d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" -JXmx900m --release --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" @"$OUT/classes.txt"

echo "[4/5] package + align"
(cd "$OUT/dex" && zip -q -u "$OUT/base.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "[5/5] sign"
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KEY_PASS" -dname "CN=LyricLife"
fi
# passwords go in through the environment, so they never show in a process list or a log
KS_PASS="$KS_PASS" KEY_PASS="$KEY_PASS" "$BT/apksigner" sign --ks "$KS" --ks-key-alias "$ALIAS" \
  --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/LyricLife.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/LyricLife.apk" | head -3

echo "Built: $OUT/LyricLife.apk ($(du -h "$OUT/LyricLife.apk" | cut -f1)), version $VERSION_NAME ($VERSION_CODE), $MODE"
