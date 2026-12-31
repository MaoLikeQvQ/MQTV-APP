package com.fongmi.android.tv.playback.vod;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Never substitute an arbitrary first episode when moving playback between sources. */
final class ResumeEpisode {
    private static final Pattern EPISODE = Pattern.compile("第?0*([0-9]+)(?:集|话|話)?");

    private ResumeEpisode() {}

    private static String number(String title) {
        var match = EPISODE.matcher(title.replaceAll("[\\s\\p{Z}]+", ""));
        return match.matches() ? match.group(1) : "";
    }

    static <T> T find(List<T> items, Function<T, String> name, String expected) {
        if (expected == null || expected.isBlank()) return null;
        String number = number(expected);
        T exact = null;
        T equivalent = null;
        int count = 0;
        for (T item : items) {
            String title = name.apply(item);
            if (expected.equalsIgnoreCase(title)) {
                if (exact != null) return null;
                exact = item;
            } else if (!number.isEmpty() && number.equals(number(title))) {
                equivalent = item;
                count++;
            }
        }
        return exact != null ? exact : count == 1 ? equivalent : null;
    }
}
