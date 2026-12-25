#!/usr/bin/env bash
# Build NoRelog Guard companion APK manually (no Gradle).
# Requires: JDK 17, Android SDK platform android-34, build-tools 34.0.0.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$PWD"
APP="$ROOT/app"
OUT="$ROOT/dist"
BUILD="$ROOT/build"
mkdir -p "$OUT" "$BUILD/classes" "$BUILD/compiled" "$BUILD/gen"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  echo "ANDROID_HOME / ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi

BUILD_TOOLS="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
AAPT2="$BUILD_TOOLS/aapt2"
D8="$BUILD_TOOLS/d8"
ZIPALIGN="$BUILD_TOOLS/zipalign"
APKSIGNER="$BUILD_TOOLS/apksigner"

for f in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER" "$ANDROID_JAR"; do
  if [ ! -e "$f" ]; then
    echo "Missing required tool/file: $f" >&2
    exit 1
  fi
done

echo "== aapt2 compile =="
"$AAPT2" compile --dir "$APP/res" -o "$BUILD/compiled/res.zip"

echo "== aapt2 link =="
"$AAPT2" link \
  -o "$BUILD/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name 1.0 \
  "$BUILD/compiled/res.zip"

echo "== javac =="
find "$APP/src" -name '*.java' > "$BUILD/sources.txt"
javac -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

echo "== d8 =="
"$D8" --lib "$ANDROID_JAR" --min-api 26 \
  --output "$BUILD" \
  $(find "$BUILD/classes" -name '*.class')

echo "== package dex =="
cp "$BUILD/unsigned.apk" "$BUILD/with-dex.apk"
(cd "$BUILD" && zip -q with-dex.apk classes.dex)

echo "== zipalign =="
"$ZIPALIGN" -f -p 4 "$BUILD/with-dex.apk" "$BUILD/aligned.apk"

echo "== debug keystore =="
KEYSTORE="$BUILD/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android -keypass android \
    -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

echo "== apksigner sign =="
"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUT/no-relog-guard-app-v1.0.apk" \
  "$BUILD/aligned.apk"

echo "== apksigner verify =="
"$APKSIGNER" verify --verbose "$OUT/no-relog-guard-app-v1.0.apk"

echo "== aapt2 dump badging =="
"$AAPT2" dump badging "$OUT/no-relog-guard-app-v1.0.apk" | head -5

ls -l "$OUT/no-relog-guard-app-v1.0.apk"
echo "APK OK: $OUT/no-relog-guard-app-v1.0.apk"
