package com.fongmi.android.tv.player;

/** One monotonic deadline per failure, independent of the per-request combination budget. */
public final class PlaybackWindow {
    public static final long ROUND_MS = 20_000;
    private static final long ATTEMPT_MS = 5_000;
    private static final long PROGRESS_MS = 500;

    public enum State { WAITING, PAUSED, STABLE, RETRY, EXPIRED }

    private long deadline;
    private long attemptDeadline;
    private long pausedAt = -1;
    private long advancingSince = -1;
    private long previousPosition = -1;
    private boolean rendered;
    private boolean stable;

    public boolean stable() {
        return stable;
    }

    public boolean active() {
        return deadline != 0;
    }

    public boolean expired(long now) {
        return active() && (pausedAt < 0 ? now : pausedAt) >= deadline;
    }

    public void beginAttempt(long now) {
        rendered = false;
        startTimer(now);
    }

    /** The same decoder may not emit a second first-frame event after a stall or seek. */
    public boolean beginRebuffer(long now, boolean playWhenReady) {
        if (!stable || !playWhenReady) return false;
        startTimer(now);
        return true;
    }

    private void startTimer(long now) {
        stable = false;
        resume(now);
        if (!active()) deadline = now + ROUND_MS;
        attemptDeadline = Math.min(deadline, now + ATTEMPT_MS);
        resetProgress();
    }

    public void firstFrame() {
        if (active()) rendered = true;
    }

    /** A seek may need a new segment. Leave one decoder retry within the existing round. */
    public void seek(long now) {
        resetProgress();
        if (!active() || !rendered || pausedAt >= 0) return;
        attemptDeadline = Math.max(attemptDeadline, Math.min(deadline, now + ROUND_MS - ATTEMPT_MS));
    }

    public void resetProgress() {
        advancingSince = -1;
        previousPosition = -1;
    }

    private void resume(long now) {
        if (pausedAt < 0) return;
        deadline += now - pausedAt;
        attemptDeadline += now - pausedAt;
        pausedAt = -1;
    }

    public State observe(long now, long position, boolean playWhenReady, boolean playing, boolean audioOnly) {
        if (!active()) return State.WAITING;
        if (!playWhenReady) {
            if (pausedAt < 0) pausedAt = now;
            resetProgress();
            return State.PAUSED;
        }
        resume(now);
        if (expired(now)) return State.EXPIRED;
        if (playing && (rendered || audioOnly) && position >= 0) {
            // A late first frame may still need one progress window. Never extend a
            // stalled attempt or the overall deadline.
            boolean advancing = previousPosition < 0 || position > previousPosition;
            if (previousPosition < 0 || position <= previousPosition) advancingSince = now;
            previousPosition = position;
            if (now - advancingSince >= PROGRESS_MS) {
                deadline = 0;
                stable = true;
                resetProgress();
                return State.STABLE;
            }
            if (advancing && now < attemptDeadline + PROGRESS_MS) return State.WAITING;
        } else resetProgress();
        return now >= attemptDeadline ? State.RETRY : State.WAITING;
    }

    public void stop() {
        stable = false;
        deadline = 0;
        pausedAt = -1;
        resetProgress();
        rendered = false;
    }
}
