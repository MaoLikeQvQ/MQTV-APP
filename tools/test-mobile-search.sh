#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-mobile-search.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVAC" -encoding UTF-8 -d "$TEST_OUTPUT" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/utils/SearchKeyword.java" \
 "$PROJECT_ROOT/tools/tests/SearchKeywordTest.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/search/SearchCoordinator.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/search/TitleGroups.java" \
 "$PROJECT_ROOT/tools/tests/MobileSearchTest.java"
"$JAVA" -cp "$TEST_OUTPUT" MobileSearchTest
"$JAVA" -cp "$TEST_OUTPUT" SearchKeywordTest
