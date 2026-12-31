package com.fongmi.android.tv.bean;

import java.util.HashMap;
import java.util.Map;

public final class BackupPreferencesTest {
    public static void main(String[] args) {
        Map<String, Object> source = new HashMap<>();
        source.put("auto_next", false);
        source.put("speed_playback", 1.25d);
        source.put("theme_color", -33L);
        source.put("danmaku_duration", 9000);
        source.put("react_display_mode", "tv");
        source.put("incognito", "true");
        source.put("danmaku_transparency", Double.POSITIVE_INFINITY);
        for (String key : new String[]{"config_0", "config_1", "uc_cookie", "quark_cookie", "plugin_decision",
                "vod.update.result.5", "doh", "ua", "keyword", "future_unknown_setting"})
            source.put(key, "sensitive");
        Map<String, Object> portable = BackupPreferences.portable(source);
        Map<String, Object> expected = Map.of("auto_next", false, "speed_playback", 1.25f, "theme_color", -33,
                "danmaku_duration", 9000L, "react_display_mode", "tv");
        if (!portable.equals(expected)) throw new AssertionError("Unexpected keys or numeric types");
        if (!BackupPreferences.portable(portable).equals(expected)) throw new AssertionError("Not round-trip safe");
        if (!BackupPreferences.portable(Map.of("react_display_mode", "sensitive")).isEmpty())
            throw new AssertionError("Arbitrary text in display mode");
        System.out.println("BackupPreferencesTest passed");
    }
}
