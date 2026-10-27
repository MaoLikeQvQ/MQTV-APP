#!/bin/sh
# Usage: ANDROID_HOME=/path/to/sdk bash tools/test-home-selection-cache.sh SERIAL RELEASE_APK [MODEL_NAME]
# Loads the final APK in a separate Android process; does not install it or modify app data.
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-"$HOME/Library/Android/sdk"}}
ADB="$SDK/platform-tools/adb"
SERIAL=${1:?Specify the Android device serial}
APK=${2:?Specify the release APK}
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-home-cache.XXXXXX")
REMOTE=""
cleanup() {
    if [ -n "$REMOTE" ]; then
        "$ADB" -s "$SERIAL" shell rm -f "$REMOTE/test.jar" "$REMOTE/release.apk" >/dev/null
        "$ADB" -s "$SERIAL" shell rmdir "$REMOTE" >/dev/null
    fi
    rm -rf "$TEST_OUTPUT"
}
trap cleanup EXIT HUP INT TERM
D8=""
ANDROID_JAR=""
for candidate in "$SDK"/build-tools/*/d8; do [ ! -f "$candidate" ] || D8="$candidate"; done
for candidate in "$SDK"/platforms/*/android.jar; do [ ! -f "$candidate" ] || ANDROID_JAR="$candidate"; done
[ -n "$D8" ] && [ -n "$ANDROID_JAR" ] || { echo "Android build tools or platform missing" >&2; exit 1; }
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
mkdir "$TEST_OUTPUT/classes"
"$JAVAC" --release 17 -encoding UTF-8 -d "$TEST_OUTPUT/classes" "$PROJECT_ROOT/tools/tests/HomeSelectionCacheTest.java"
"$D8" --lib "$ANDROID_JAR" --min-api 24 --output "$TEST_OUTPUT/test.jar" "$TEST_OUTPUT/classes/HomeSelectionCacheTest.class"
REMOTE=$("$ADB" -s "$SERIAL" shell mktemp -d /data/local/tmp/tv-home-cache.XXXXXX | tr -d '\r')
"$ADB" -s "$SERIAL" push "$TEST_OUTPUT/test.jar" "$REMOTE/test.jar" >/dev/null
"$ADB" -s "$SERIAL" push "$APK" "$REMOTE/release.apk" >/dev/null
"$ADB" -s "$SERIAL" shell "CLASSPATH=$REMOTE/test.jar:$REMOTE/release.apk app_process /system/bin HomeSelectionCacheTest ${3:-}"
