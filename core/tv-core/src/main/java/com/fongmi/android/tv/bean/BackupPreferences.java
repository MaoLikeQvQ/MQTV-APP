package com.fongmi.android.tv.bean;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Only portable viewing preferences belong in a backup. Runtime credentials and caches never do. */
final class BackupPreferences {
    private static final Set<String> TOGGLES = Set.of(
            "auto_next", "incognito", "adblock", "update", "zhuyin", "speed_skip_silence",
            "danmaku_load", "danmaku_auto", "danmaku_spider_first", "danmaku_show", "danmaku_text_bold",
            "danmaku_show_scroll", "danmaku_show_top", "danmaku_show_bottom", "danmaku_show_reverse",
            "danmaku_show_positioned", "danmaku_show_subtitle", "danmaku_show_special");
    private static final Set<String> INTEGERS = Set.of(
            "size", "scale", "background", "theme_color", "wall", "wall_color", "wall_type", "site_mode",
            "danmaku_style_mode", "danmaku_color_mode", "danmaku_max_on_screen", "danmaku_max_scroll_lines",
            "danmaku_max_top_lines", "danmaku_max_bottom_lines");
    private static final Set<String> DURATIONS = Set.of(
            "danmaku_duration", "danmaku_fixed_duration", "danmaku_time_offset");
    private static final Set<String> SCALES = Set.of(
            "speed_playback", "speed_long_press", "speed", "danmaku_text_scale", "danmaku_transparency",
            "danmaku_shadow_transparency", "danmaku_stroke_width_multiplier", "danmaku_projection_offset_x",
            "danmaku_projection_offset_y", "danmaku_projection_transparency", "danmaku_scroll_area_ratio",
            "danmaku_line_spacing", "danmaku_scroll_gap_ratio");

    private BackupPreferences() {}

    static Map<String, Object> portable(Map<String, ?> source) {
        Map<String, Object> result = new HashMap<>();
        source.forEach((key, value) -> {
            if (value instanceof Boolean && TOGGLES.contains(key)) result.put(key, value);
            if (value instanceof Number number) {
                if (INTEGERS.contains(key)) result.put(key, number.intValue());
                if (DURATIONS.contains(key)) result.put(key, number.longValue());
                if (SCALES.contains(key) && Float.isFinite(number.floatValue())) result.put(key, number.floatValue());
            }
            if ("react_display_mode".equals(key) && value instanceof String mode
                    && Set.of("auto", "phone", "tablet", "tv").contains(mode)) result.put(key, mode);
        });
        return result;
    }
}
