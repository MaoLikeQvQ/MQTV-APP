#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-recent-search.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JSON_JAR=${JSON_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.json/json" -name 'json-20180813.jar' -print -quit)}
[ -f "$JSON_JAR" ] || { echo 'Set JSON_JAR to the resolved org.json JAR' >&2; exit 1; }
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVAC" -encoding UTF-8 -cp "$JSON_JAR" -d "$TEST_OUTPUT" \
 "$PROJECT_ROOT/tools/recent-search-fixtures/com/fongmi/android/tv/setting/Setting.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/search/RecentSearches.java" \
 "$PROJECT_ROOT/tools/tests/RecentSearchesTest.java"
"$JAVA" -cp "$TEST_OUTPUT:$JSON_JAR" RecentSearchesTest
