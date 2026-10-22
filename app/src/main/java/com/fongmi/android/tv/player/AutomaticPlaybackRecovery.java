package com.fongmi.android.tv.player;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Attempts belong to one playback request and survive READY notifications. */
public final class AutomaticPlaybackRecovery {

    private final Set<Mode> attempted = new HashSet<>();
    private final Set<Mode> formatRetried = new HashSet<>();

    public record Mode(boolean mpv, boolean software) {
    }

    public Mode next(Mode current, boolean allowMpv, boolean decodeError) {
        attempted.add(current);
        Mode sameEngine = new Mode(current.mpv(), !current.software());
        List<Mode> candidates = decodeError
                ? List.of(sameEngine, new Mode(!current.mpv(), false), new Mode(!current.mpv(), true))
                : List.of(new Mode(!current.mpv(), current.software()), sameEngine, new Mode(!current.mpv(), !current.software()));
        for (Mode mode : candidates) {
            if ((!mode.mpv() || allowMpv) && attempted.add(mode)) return mode;
        }
        return null;
    }

    public boolean retryFormat(Mode current) {
        return formatRetried.add(current);
    }

    public void reset() {
        attempted.clear();
        formatRetried.clear();
    }
}
