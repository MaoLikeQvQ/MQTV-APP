package com.fongmi.android.tv.api;

import org.junit.Test;
import okhttp3.HttpUrl;

import static org.junit.Assert.assertEquals;

public class CoverUrlTest {
    private final HttpUrl base = HttpUrl.get("https://media.example/path/vod/index.php?key=example");

    @Test public void resolvesCmsPathsRelativeToTheFinalResponse() {
        assertEquals("https://media.example/path/cover.jpg", SiteApi.resolveCover(base, "../cover.jpg"));
        assertEquals("https://media.example/cover.jpg", SiteApi.resolveCover(base, "/cover.jpg"));
        assertEquals("https://cdn.example/cover.jpg", SiteApi.resolveCover(base, "//cdn.example/cover.jpg"));
    }

    @Test public void keepsImageHeadersOutOfUrlResolution() {
        String headers = "@Referer=https://media.example/home/@User-Agent=Player 1";
        assertEquals("https://media.example/art.jpg" + headers, SiteApi.resolveCover(base, "/art.jpg" + headers));
        assertEquals(headers, SiteApi.resolveCover(base, headers));
    }

    @Test public void leavesEmptyAndAbsoluteReferencesAlone() {
        for (String value : new String[]{"", "data:image/png;base64,AA==", "https://cdn.example/a.jpg?x=1", "content://media/1"}) {
            assertEquals(value, SiteApi.resolveCover(base, value));
        }
    }
}
