package com.fongmi.android.tv.utils;

import java.util.HashMap;
import java.util.Map;

/** Only presses handled by the player may arm a playback action on release. */
public final class PlaybackKeyEvents {

    private final Map<Integer, Press> pressed = new HashMap<>();

    public boolean down(int keyCode, int deviceId, long downTime, int repeatCount) {
        if (repeatCount > 0) return matches(keyCode, deviceId, downTime);
        pressed.put(keyCode, new Press(deviceId, downTime));
        return true;
    }

    public boolean up(int keyCode, int deviceId, long downTime) {
        if (!matches(keyCode, deviceId, downTime)) return false;
        pressed.remove(keyCode);
        return true;
    }

    private boolean matches(int keyCode, int deviceId, long downTime) {
        Press press = pressed.get(keyCode);
        // Some remotes report the release time as downTime. An earlier press is stale.
        return press != null && deviceId == press.deviceId() && downTime >= press.downTime();
    }

    public void reset() {
        pressed.clear();
    }

    private record Press(int deviceId, long downTime) {}
}
