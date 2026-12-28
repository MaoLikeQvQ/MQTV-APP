package com.fongmi.android.tv.player;

import com.fongmi.android.tv.api.policy.SourcePolicy;

import java.net.URI;
import java.util.Locale;

/** Budgets for speculative work only. Never read or overwrite the legacy manual limits. */
public final class PlaybackPreset {
    public static final int DISK_THREADS = 2;
    public static final long DISK_DURATION_MS = 60_000;
    private static final long MIB = 1024L * 1024L;
    private static final long CACHE_LIMIT = 256 * MIB;
    private static final long STORAGE_RESERVE = 128 * MIB;

    private PlaybackPreset() {}

    public static long cacheBudget(long used, long available) {
        // Existing cached bytes can be evicted and reused without consuming additional space.
        long reusable = Math.max(0, used);
        long free = Math.max(0, available - STORAGE_RESERVE);
        return Math.min(CACHE_LIMIT, reusable + free / 2);
    }

    public static boolean canWriteAhead(long available) {
        return available > STORAGE_RESERVE;
    }

    /** Only direct CMS media can be read ahead. A resolver may mutate a cloud drive. */
    public static boolean directMedia(int type, String api, String playUrl, String url, boolean netdisk) {
        if ((type != 0 && type != 1) || netdisk || playUrl == null || !playUrl.isEmpty()) return false;
        if (SourcePolicy.netdiskShare(url) || !http(api) || !http(url)) return false;
        try {
            URI media = URI.create(url);
            if (media.getHost() == null || media.getUserInfo() != null) return false;
            String path = media.getPath().toLowerCase(Locale.ROOT);
            return path.endsWith(".mp4") || path.endsWith(".m3u8");
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private static boolean http(String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://"));
    }
}
