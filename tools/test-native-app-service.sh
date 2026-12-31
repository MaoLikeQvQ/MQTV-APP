#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-native-app.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVAC" -encoding UTF-8 -d "$TEST_OUTPUT" "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/webui/service/NativeAppInput.java" "$PROJECT_ROOT/tools/tests/NativeAppInputTest.java"
"$JAVA" -cp "$TEST_OUTPUT" NativeAppInputTest
"$JAVAC" -encoding UTF-8 -d "$TEST_OUTPUT" "$PROJECT_ROOT/app/src/main/java/com/fongmi/android/tv/webui/NativeRequestPolicy.java" "$PROJECT_ROOT/tools/react-native/NativeRequestPolicyTest.java"
"$JAVA" -cp "$TEST_OUTPUT" NativeRequestPolicyTest
