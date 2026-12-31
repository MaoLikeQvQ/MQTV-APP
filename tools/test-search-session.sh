#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-search-session.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVAC" -encoding UTF-8 -d "$TEST_OUTPUT" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/search/SearchCoordinator.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/search/SearchSession.java" \
 "$PROJECT_ROOT/tools/tests/SearchSessionTest.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/search/SearchConcurrency.java" \
 "$PROJECT_ROOT/tools/tests/SearchConcurrencyTest.java"
"$JAVA" -cp "$TEST_OUTPUT" SearchSessionTest

"$JAVA" -cp "$TEST_OUTPUT" SearchConcurrencyTest
