#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-quark-cache.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
JSON_JAR=${JSON_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.json/json" -name 'json-20180813.jar' -print -quit)}
OKHTTP_JAR=${OKHTTP_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.squareup.okhttp3/okhttp/3.12.11" -name 'okhttp-3.12.11.jar' -print -quit)}
OKIO_JAR=${OKIO_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.squareup.okio/okio/1.15.0" -name 'okio-1.15.0.jar' -print -quit)}
JSOUP_JAR=${JSOUP_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.jsoup/jsoup/1.22.2" -name 'jsoup-1.22.2.jar' -print -quit)}
for dependency in "$JSON_JAR" "$OKHTTP_JAR" "$OKIO_JAR" "$JSOUP_JAR"; do
    [ -f "$dependency" ] || { echo 'Set JSON_JAR, OKHTTP_JAR, OKIO_JAR and JSOUP_JAR to the resolved JVM JARs' >&2; exit 1; }
done
CLASSPATH="$JSON_JAR:$OKHTTP_JAR:$OKIO_JAR:$JSOUP_JAR"
find "$PROJECT_ROOT/tools/netdisk-regression/fixtures" -name '*.java' > "$TEST_OUTPUT/sources"
printf '%s\n' \
    "$PROJECT_ROOT/tools/tests/fixtures/com/fongmi/tv/core/TvCore.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/config/NetdiskAccess.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/policy/SourcePolicy.java" \
    "$PROJECT_ROOT/tools/netdisk-regression/NetdiskAccessTest.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/netdisk/QuarkDrive.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/netdisk/QuarkPlaybackCache.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/netdisk/WoggSpider.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/netdisk/UcDrive.java" \
    "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/netdisk/UcPlaybackCache.java" \
    "$PROJECT_ROOT/tools/netdisk-regression/QuarkDriveRegressionTest.java" \
    "$PROJECT_ROOT/tools/netdisk-regression/UcDriveRegressionTest.java" \
    "$PROJECT_ROOT/tools/netdisk-regression/WoggSpiderRegressionTest.java" >> "$TEST_OUTPUT/sources"
"$JAVAC" -encoding UTF-8 -cp "$CLASSPATH" -d "$TEST_OUTPUT" @"$TEST_OUTPUT/sources"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.NetdiskAccessTest "$TEST_OUTPUT"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.QuarkDriveRegressionTest scan "$TEST_OUTPUT/cache.json" "$TEST_OUTPUT/episode-id"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.QuarkDriveRegressionTest resume "$TEST_OUTPUT/cache.json" "$TEST_OUTPUT/episode-id"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.WoggSpiderRegressionTest "$TEST_OUTPUT/wogg-cache.json"

"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.UcDriveRegressionTest "$TEST_OUTPUT/uc-cache.json"
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.WoggSpiderRegressionTest "$TEST_OUTPUT/uc-wogg-cache.json" uc
"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.WoggSpiderRegressionTest "$TEST_OUTPUT/mixed-wogg-cache.json" uc-mixed

"$JAVA" -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.WoggSpiderRegressionTest "$TEST_OUTPUT/quark-mixed-wogg-cache.json" quark-mixed
"$JAVA" -Dfixture.flavor=leanback -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.WoggSpiderRegressionTest "$TEST_OUTPUT/tv-quark-wogg-cache.json" quark-mixed
"$JAVA" -Dfixture.flavor=leanback -cp "$TEST_OUTPUT:$CLASSPATH" com.fongmi.android.tv.api.netdisk.WoggSpiderRegressionTest "$TEST_OUTPUT/tv-uc-wogg-cache.json" uc-mixed
