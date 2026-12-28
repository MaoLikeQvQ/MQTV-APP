package com.fongmi.android.tv.player;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Attempts belong to one playback request and survive READY notifications. */
public final class AutomaticPlaybackRecovery {

    private final Set<Mode> attempted = new HashSet<>();
    private final Set<Mode> formatRetried = new HashSet<>();
    private long lastPositionMs;

    public void setPosition(long positionMs) {
        lastPositionMs = Math.max(0, positionMs);
    }

    // A replacement decoder may briefly report a position near zero before applying its seek.
    // Only a seek or a change of media item (setPosition) may move this checkpoint backwards.
    public void recordProgress(long positionMs) {
        lastPositionMs = Math.max(lastPositionMs, positionMs);
    }

    public long resumePosition(long reportedMs) {
        recordProgress(reportedMs);
        return lastPositionMs;
    }

    public record Mode(boolean mpv, boolean software) {
    }

    public Mode next(Mode current, boolean allowMpv, boolean decodeError) {
        return next(current, allowMpv, true, decodeError);
    }

    public Mode next(Mode current, boolean allowMpv, boolean allowMpvHardware, boolean decodeError) {
        attempted.add(current);
        Mode sameEngine = new Mode(current.mpv(), !current.software());
        List<Mode> candidates = decodeError
                ? List.of(sameEngine, new Mode(!current.mpv(), false), new Mode(!current.mpv(), true))
                : List.of(new Mode(!current.mpv(), current.software()), new Mode(!current.mpv(), !current.software()), sameEngine);
        for (Mode mode : candidates) {
            if (mode.mpv() && (!allowMpv || !mode.software() && !allowMpvHardware)) continue;
            if (attempted.add(mode)) return mode;
        }
        return null;
    }

    public boolean retryFormat(Mode current) {
        return formatRetried.add(current);
    }

    public void reset() {
        lastPositionMs = 0;
        attempted.clear();
        formatRetried.clear();
    }
}
