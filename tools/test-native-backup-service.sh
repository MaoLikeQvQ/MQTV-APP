#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-native-backup.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
JSON_JAR=${JSON_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.json/json" -name 'json-20180813.jar' -print -quit)}
[ -n "$JSON_JAR" ] || { echo 'Set JSON_JAR to the resolved org.json JAR' >&2; exit 1; }
find "$PROJECT_ROOT/tools/react-native/backup-fixtures" -name '*.java' > "$TEST_OUTPUT/sources"
printf '%s\n' \
    "$PROJECT_ROOT/tools/react-native/search-fixtures/android/util/Log.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/webui/service/NativeBackupService.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/webui/service/NativeAppInput.java" \
    "$PROJECT_ROOT/tools/tests/NativeBackupServiceTest.java" >> "$TEST_OUTPUT/sources"
printf '%s\n' "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/bean/BackupPreferences.java" \
    "$PROJECT_ROOT/tools/tests/BackupPreferencesTest.java" >> "$TEST_OUTPUT/sources"
"$JAVAC" -encoding UTF-8 -cp "$JSON_JAR" -d "$TEST_OUTPUT" @"$TEST_OUTPUT/sources"
"$JAVA" -cp "$TEST_OUTPUT:$JSON_JAR" com.fongmi.android.tv.webui.service.NativeBackupServiceTest
"$JAVA" -cp "$TEST_OUTPUT:$JSON_JAR" com.fongmi.android.tv.bean.BackupPreferencesTest
