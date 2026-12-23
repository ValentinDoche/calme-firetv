#!/usr/bin/env bash
# Compile le launcher Calme sans Gradle : aapt2 + javac + d8 + apksigner.
# Usage : bash build.sh   (depuis Git Bash)
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd -W 2>/dev/null || pwd)"
TOOLS="$HERE/../tools"
JDK="$(ls -d "$TOOLS"/jdk/*/ | head -1)"
BT="$(ls -d "$TOOLS"/sdk/build-tools/*/ | head -1)"
ANDROID_JAR="$(ls "$TOOLS"/sdk/platforms/*/android.jar | head -1)"
JAVA="${JDK}bin/java.exe"
JAVAC="${JDK}bin/javac.exe"
JAR="${JDK}bin/jar.exe"
KEYTOOL="${JDK}bin/keytool.exe"

VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-0.1}"
OUT="$HERE/build"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

"${BT}aapt2.exe" compile --dir "$HERE/res" -o "$OUT/res.zip"
"${BT}aapt2.exe" link -o "$OUT/calme-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$HERE/AndroidManifest.xml" --java "$OUT/gen" \
  --min-sdk-version 22 --target-sdk-version 25 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  "$OUT/res.zip"

find "$HERE/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVAC" -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$JAVA" -cp "${BT}lib/d8.jar" com.android.tools.r8.D8 --release --min-api 22 \
  --lib "$ANDROID_JAR" --output "$OUT/dex" @"$OUT/classes.txt"

"$JAR" uf "$OUT/calme-unsigned.apk" -C "$OUT/dex" classes.dex
# Pas avec aapt2 -A : sous Windows il ecrit des chemins en "\", illisibles pour Android.
"$JAR" uf "$OUT/calme-unsigned.apk" -C "$HERE" assets
"${BT}zipalign.exe" -f 4 "$OUT/calme-unsigned.apk" "$OUT/calme-aligned.apk"

# Cle de signature locale (debug), creee une seule fois et gardee hors de build/.
KS="$HERE/calme-debug.keystore"
if [ ! -f "$KS" ]; then
  "$KEYTOOL" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias calme -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Calme Debug" >/dev/null 2>&1
fi
"$JAVA" -jar "${BT}lib/apksigner.jar" sign --ks "$KS" --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias calme \
  --out "$OUT/calme.apk" "$OUT/calme-aligned.apk"

ls -l "$OUT/calme.apk"
