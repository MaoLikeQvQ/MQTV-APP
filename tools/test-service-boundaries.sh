#!/bin/sh
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
out=$(mktemp -d "${TMPDIR:-/tmp}/tv-service-boundaries.XXXXXX")
trap 'rm -rf "$out"' EXIT HUP INT TERM
core="$root/core/tv-core/src/main/java/com/fongmi/android/tv"
jar() {
    find "$HOME/.gradle/caches" \( -name "$1.jar" -o -name "jetified-$1.jar" \) -print -quit
}
json=${JSON_JAR:-$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.json/json" -name 'json-*.jar' -print -quit)}
okhttp=${OKHTTP_JAR:-$(jar okhttp-3.12.11)}
okio=${OKIO_JAR:-$(jar okio-1.15.0)}
for file in "$json" "$okhttp" "$okio"; do
    [ -f "$file" ] || { echo "Set JSON_JAR, OKHTTP_JAR and OKIO_JAR to cached JVM jars" >&2; exit 1; }
done
classpath="$json:$okhttp:$okio"
cat > "$out/Build.java" <<'JAVA'
package android.os;
public final class Build {
    public static final class VERSION { public static final int SDK_INT = 24; }
    public static final String[] SUPPORTED_ABIS = {"armeabi-v7a"};
}
JAVA
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -encoding UTF-8 -cp "$classpath" -d "$out" \
    "$out/Build.java" "$root/tools/tests/fixtures/com/fongmi/tv/core/TvCore.java" "$core/api/config/ServiceEndpoint.java" \
    "$core/update/UpdateService.java" "$core/utils/UpdateCache.java" \
    "$root/tools/tests/ServiceBoundaryTest.java" "$root/tools/tests/UpdateCacheTest.java"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Dfixture.flavor=leanback -cp "$out:$classpath" com.fongmi.android.tv.api.config.ServiceBoundaryTest
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$out:$classpath" UpdateCacheTest
if grep -R -n -E --include='*.java' 'ResourceQualityReporter|resource-quality-pending.json' "$root/app/src" "$root/core/tv-core/src"; then
    echo "Legacy reporting must not read or forward queued events" >&2
    exit 1
fi
