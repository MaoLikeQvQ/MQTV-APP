#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-source-policy.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVAC" -encoding UTF-8 -d "$TEST_OUTPUT" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/policy/SourcePolicy.java" \
 "$PROJECT_ROOT/tools/tests/SourcePolicyTest.java"
"$JAVA" -cp "$TEST_OUTPUT" SourcePolicyTest
