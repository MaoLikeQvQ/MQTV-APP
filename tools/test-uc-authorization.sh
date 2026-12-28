#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-uc-auth.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
JSON_JAR=${JSON_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.json/json" -name 'json-20180813.jar' -print -quit)}
OKHTTP_JAR=${OKHTTP_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.squareup.okhttp3/okhttp/3.12.11" -name 'okhttp-3.12.11.jar' -print -quit)}
OKIO_JAR=${OKIO_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.squareup.okio/okio/1.15.0" -name 'okio-1.15.0.jar' -print -quit)}
for dependency in "$JSON_JAR" "$OKHTTP_JAR" "$OKIO_JAR"; do
    [ -f "$dependency" ] || { echo 'Set JSON_JAR, OKHTTP_JAR and OKIO_JAR to the resolved JVM JARs' >&2; exit 1; }
done
JUNIT_JAR=${JUNIT_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/junit/junit" -name 'junit-4.13.2.jar' -print -quit)}
HAMCREST_JAR=${HAMCREST_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.hamcrest/hamcrest-core" -name 'hamcrest-core-1.3.jar' -print -quit)}
CLASSPATH="$JSON_JAR:$OKHTTP_JAR:$OKIO_JAR:$JUNIT_JAR:$HAMCREST_JAR"
"$JAVAC" -encoding UTF-8 -cp "$CLASSPATH" -d "$TEST_OUTPUT" "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/UcLogin.java" "$PROJECT_ROOT/tools/uc-auth-regression/com/fongmi/android/tv/api/config/UcAuthorization.java" "$PROJECT_ROOT/tools/uc-auth-regression/UcLoginRegressionTest.java"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.UcLoginRegressionTest
"$JAVAC" -encoding UTF-8 -cp "$CLASSPATH" -d "$TEST_OUTPUT" "$PROJECT_ROOT/core/catvod/src/main/java/com/github/catvod/net/interceptor/UcAuthInterceptor.java" "$PROJECT_ROOT/core/catvod/src/test/java/com/github/catvod/net/interceptor/UcAuthInterceptorTest.java"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" org.junit.runner.JUnitCore com.github.catvod.net.interceptor.UcAuthInterceptorTest
