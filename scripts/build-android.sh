#!/usr/bin/env bash
# Builds NetStar Escapes with the Android SDK's own tools, no Gradle: aapt2 for resources and the
# manifest, javac for the sources, d8 for the dex, zipalign and apksigner for the finished APK.
#
# The APK lands in android/NetStarEscapes.apk. The SDK is looked for in ANDROID_HOME,
# ANDROID_SDK_ROOT, then the usual per-user location that Android Studio and sdkmanager install into.

set -euo pipefail
cd "$(dirname "$0")/.."

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-$HOME/Android/Sdk}}}"
PLATFORM="$SDK/platforms/android-34/android.jar"
OUT="android/build"
APK="android/NetStarEscapes.apk"

BT=""
for version in 37.0.0 36.1.0 36.0.0 35.0.1 35.0.0 34.0.0; do
  if [ -d "$SDK/build-tools/$version" ]; then
    BT="$SDK/build-tools/$version"
    break
  fi
done
if [ -z "$BT" ]; then
  echo "no build-tools installed under $SDK/build-tools" >&2
  exit 1
fi
echo "build-tools $(basename "$BT")"

EXE=""
if [ -e "$BT/aapt2.exe" ]; then EXE=".exe"; fi

for tool in "$BT/aapt2$EXE" "$BT/zipalign$EXE" "$BT/lib/d8.jar" "$BT/lib/apksigner.jar" "$PLATFORM"; do
  if [ ! -e "$tool" ]; then
    echo "missing $tool" >&2
    echo "install it with: sdkmanager \"build-tools;34.0.0\" \"platforms;android-34\"" >&2
    exit 1
  fi
done

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JAVAC="$JAVA_HOME/bin/javac"
  JAVA="$JAVA_HOME/bin/java"
  JAR="$JAVA_HOME/bin/jar"
  KEYTOOL="$JAVA_HOME/bin/keytool"
else
  JAVAC=javac
  JAVA=java
  JAR=jar
  KEYTOOL=keytool
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "resources"
"$BT/aapt2$EXE" compile --dir android/res -o "$OUT/res.zip"
"$BT/aapt2$EXE" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest android/AndroidManifest.xml \
  --java "$OUT/gen" \
  -A android/assets \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  "$OUT/res.zip"

echo "java"
# shellcheck disable=SC2046
"$JAVAC" -nowarn -Xlint:-options -source 11 -target 11 -classpath "$PLATFORM" -d "$OUT/classes" \
  $(find android/src "$OUT/gen" -name '*.java')

echo "dex"
# shellcheck disable=SC2046
"$JAVA" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && "$JAR" uf ../unsigned.apk .)
"$BT/zipalign$EXE" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE="android/debug.keystore"
STOREPASS="android"
KEYPASS="android"
KEYALIAS="androiddebugkey"
if [ -n "${NETSTAR_ESCAPES_KEYSTORE:-}" ]; then
  KEYSTORE="$NETSTAR_ESCAPES_KEYSTORE"
  STOREPASS="${NETSTAR_ESCAPES_KEYSTORE_PASSWORD:-}"
  KEYPASS="${NETSTAR_ESCAPES_KEY_PASSWORD:-$STOREPASS}"
  KEYALIAS="${NETSTAR_ESCAPES_KEY_ALIAS:-}"
  if [ -z "$STOREPASS" ] || [ -z "$KEYPASS" ] || [ -z "$KEYALIAS" ]; then
    echo "release keystore needs NETSTAR_ESCAPES_KEYSTORE_PASSWORD, NETSTAR_ESCAPES_KEY_ALIAS and NETSTAR_ESCAPES_KEY_PASSWORD" >&2
    exit 1
  fi
  if [ ! -f "$KEYSTORE" ]; then
    echo "release keystore not found: $KEYSTORE" >&2
    exit 1
  fi
elif [ ! -f "$KEYSTORE" ]; then
  "$KEYTOOL" -genkeypair -noprompt \
    -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=NetStar Escapes, O=NetStar Shell" > /dev/null 2>&1
  echo "made $KEYSTORE"
fi

"$JAVA" -jar "$BT/lib/apksigner.jar" sign \
  --ks "$KEYSTORE" --ks-pass "pass:$STOREPASS" --key-pass "pass:$KEYPASS" \
  --ks-key-alias "$KEYALIAS" \
  --out "$APK" "$OUT/aligned.apk"

"$JAVA" -jar "$BT/lib/apksigner.jar" verify "$APK" > /dev/null
echo "signed and verified"
ls -lh "$APK" | awk '{print $5, $9}'
