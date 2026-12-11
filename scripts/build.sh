#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build"
ANDROID_SDK="${ANDROID_SDK:?Set ANDROID_SDK to the Android SDK path}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_SDK/build-tools/35.0.0}"
ANDROID_JAR="${ANDROID_JAR:-$ANDROID_SDK/platforms/android-35/android.jar}"
JAVAC="${JAVAC:-javac}"
KEYSTORE="${KEYSTORE:-$OUT/debug.keystore}"

command -v "$JAVAC" >/dev/null || { echo "javac not found"; exit 1; }
[ -f "$ANDROID_JAR" ] || { echo "android.jar not found: $ANDROID_JAR"; exit 1; }
[ -x "$BUILD_TOOLS/aapt2" ] || { echo "aapt2 not found in $BUILD_TOOLS"; exit 1; }
[ -f "$ROOT/app/assets/sing-box" ] || { echo "Run scripts/fetch-core.sh first"; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

find "$ROOT/app/src" -name '*.java' > "$OUT/sources.txt"
"$JAVAC" -source 17 -target 17 -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

"$BUILD_TOOLS/d8" --min-api 30 --lib "$ANDROID_JAR" --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')

"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/app/res" -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/unsigned.apk" \
    --manifest "$ROOT/app/AndroidManifest.xml" \
    -I "$ANDROID_JAR" \
    --min-sdk-version 30 --target-sdk-version 35 \
    -A "$ROOT/app/assets" -R "$OUT/res.zip" --auto-add-overlay

(cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes.dex)
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" -alias debug \
        -storepass android -keypass android \
        -dname "CN=GeekTUN" -keyalg RSA -keysize 2048 -validity 10000
fi

"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android \
    --key-pass pass:android --out "$ROOT/GeekTUN.apk" "$OUT/aligned.apk"

echo "Built $ROOT/GeekTUN.apk"
