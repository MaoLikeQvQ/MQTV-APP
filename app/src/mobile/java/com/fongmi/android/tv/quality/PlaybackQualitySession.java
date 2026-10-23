package com.fongmi.android.tv.quality;

/** One playback attempt, measured with caller-provided monotonic milliseconds. */
public final class PlaybackQualitySession {
    public record Snapshot(boolean success, boolean error, long durationMs, long startupMs,
                           long watchMs, long bufferMs, int bufferCount) {
        /** Leaving before playback starts is a cancellation, not evidence of source failure. */
        public boolean reportable() { return success || error; }
    }

    private final long createdAt;
    private long lastAt;
    private long firstPlayingAt = -1;
    private long playingAt = -1;
    private long bufferingAt = -1;
    private long watchMs;
    private long bufferMs;
    private int bufferCount;
    private boolean paused;
    private boolean seeking;
    private boolean failed;
    private Snapshot finished;

    public PlaybackQualitySession(long now) {
        createdAt = lastAt = now;
    }

    private long time(long now) {
        return lastAt = Math.max(lastAt, now);
    }

    private void stopPlaying(long now) {
        if (playingAt < 0) return;
        watchMs += now - playingAt;
        playingAt = -1;
    }

    private void stopBuffering(long now) {
        if (bufferingAt < 0) return;
        bufferMs += now - bufferingAt;
        bufferingAt = -1;
    }

    public void playing(boolean playing, long now) {
        if (finished != null) return;
        now = time(now);
        if (!playing) {
            stopPlaying(now);
            return;
        }
        stopBuffering(now);
        if (firstPlayingAt < 0) firstPlayingAt = now;
        if (playingAt < 0) playingAt = now;
        paused = seeking = false;
    }

    public void buffering(boolean buffering, long now) {
        if (finished != null) return;
        now = time(now);
        if (!buffering) {
            stopBuffering(now);
            return;
        }
        stopPlaying(now);
        // Startup and explicit user actions are not rebuffering evidence.
        if (firstPlayingAt < 0 || paused || seeking || bufferingAt >= 0) return;
        bufferingAt = now;
        bufferCount++;
    }

    public void seek(long now) {
        if (finished != null) return;
        now = time(now);
        stopPlaying(now);
        stopBuffering(now);
        seeking = true;
    }

    /** Call before user pause or entering the background, not for every isPlaying=false event. */
    public void pause(long now) {
        if (finished != null) return;
        now = time(now);
        stopPlaying(now);
        stopBuffering(now);
        paused = true;
    }

    /** Restores playback intent; watch time only resumes after playing(true). */
    public void resume(long now) {
        if (finished != null) return;
        time(now);
        paused = false;
    }

    public void error(long now) {
        if (finished != null) return;
        now = time(now);
        stopPlaying(now);
        stopBuffering(now);
        failed = true;
    }

    public Snapshot finish(long now) {
        if (finished != null) return finished;
        now = time(now);
        stopPlaying(now);
        stopBuffering(now);
        finished = new Snapshot(firstPlayingAt >= 0, failed, now - createdAt,
                firstPlayingAt < 0 ? -1 : firstPlayingAt - createdAt,
                watchMs, bufferMs, bufferCount);
        return finished;
    }
}
