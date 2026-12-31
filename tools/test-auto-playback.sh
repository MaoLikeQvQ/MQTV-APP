#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEST_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/tv-auto-playback.XXXXXX")
trap 'rm -rf "$TEST_OUTPUT"' EXIT HUP INT TERM
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVAC" -encoding UTF-8 -d "$TEST_OUTPUT" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/player/AutomaticPlaybackRecovery.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/player/PlaybackWindow.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/player/PlaybackPreset.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/player/media/MediaCacheKey.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/playback/vod/VodResumeCache.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/playback/vod/ResumeEpisode.java" \
 "$PROJECT_ROOT/tools/tests/VodResumeCacheTest.java" \
 "$PROJECT_ROOT/tools/tests/MediaCacheKeyTest.java" \
 "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/api/policy/SourcePolicy.java" \
 "$PROJECT_ROOT/app/src/main/java/com/fongmi/android/tv/utils/PlaybackKeyEvents.java" \
 "$PROJECT_ROOT/tools/tests/PlaybackKeyEventsTest.java" \
 "$PROJECT_ROOT/tools/tests/PlaybackPresetTest.java" \
 "$PROJECT_ROOT/tools/tests/AutomaticPlaybackRecoveryTest.java"
"$JAVA" -cp "$TEST_OUTPUT" AutomaticPlaybackRecoveryTest
"$JAVA" -cp "$TEST_OUTPUT" PlaybackPresetTest
"$JAVA" -cp "$TEST_OUTPUT" MediaCacheKeyTest
"$JAVA" -cp "$TEST_OUTPUT" com.fongmi.android.tv.playback.vod.VodResumeCacheTest
"$JAVA" -cp "$TEST_OUTPUT" PlaybackKeyEventsTest

# A source checkout without the local Media3 build can still test the pure playback policy.
MEDIA3="$PROJECT_ROOT/vendor/player/lib-datasource-release.aar"
if [ -f "$MEDIA3" ]; then
    unzip -p "$MEDIA3" classes.jar > "$TEST_OUTPUT/datasource.jar"
    CP="$TEST_OUTPUT:$TEST_OUTPUT/datasource.jar"
    "$JAVAC" -encoding UTF-8 -cp "$CP" -d "$TEST_OUTPUT" \
        "$PROJECT_ROOT/core/tv-core/src/main/java/com/fongmi/android/tv/player/exo/ScopedMediaCache.java" \
        "$PROJECT_ROOT/tools/tests/ScopedMediaCacheTest.java"
    "$JAVA" -cp "$CP" com.fongmi.android.tv.player.exo.ScopedMediaCacheTest
else
    echo "SKIP: local Media3 AAR unavailable for ScopedMediaCacheTest"
fi
