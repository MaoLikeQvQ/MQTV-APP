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
    private static final Budget NORMAL = new Budget(DISK_THREADS, DISK_DURATION_MS, 10_000, 64 * 1024 * 1024);
    private static final Budget LIMITED = new Budget(1, 20_000, 3_000, 16 * 1024 * 1024);

    private PlaybackPreset() {}

    public record Budget(int diskThreads, long diskDurationMs, long nextDurationMs, int nextBufferBytes) {}

    public static Budget budget(boolean lowRam, int heapMb) {
        return lowRam || heapMb <= 128 ? LIMITED : NORMAL;
    }

    enum ReadAhead {
        NONE(false, false), CURRENT(true, false), BOTH(true, true), NEXT(false, true);

        final boolean disk;
        final boolean next;

        ReadAhead(boolean disk, boolean next) {
            this.disk = disk;
            this.next = next;
        }
    }

    static ReadAhead readAhead(ReadAhead previous, boolean unmetered, boolean lowMemory,
                               long bufferedMs, long remainingMs, float speed) {
        if (!unmetered || lowMemory) return ReadAhead.NONE;
        // Audio draining can leave the playhead at the end just before STATE_ENDED.
        // Keep an existing next source across that tick, without starting a new read.
        if (remainingMs >= 0 && remainingMs <= 250 && previous.next) return ReadAhead.NEXT;
        if (bufferedMs <= 0 || remainingMs == 0) return ReadAhead.NONE;
        // A fully buffered short tail needs no more disk work and must not evict the next episode.
        // The position and buffer are sampled separately while playback advances.
        if (remainingMs > 0 && bufferedMs >= remainingMs - 250) return ReadAhead.NEXT;
        // Keep a reserve in wall-clock time. Separate entry and exit thresholds avoid restart loops.
        double reserveMs = bufferedMs / Math.max(1f, speed);
        if (reserveMs < (previous.disk ? 5_000 : 12_000)) return ReadAhead.NONE;
        return reserveMs >= (previous.next ? 10_000 : 20_000) ? ReadAhead.BOTH : ReadAhead.CURRENT;
    }

    public static boolean nearEpisodeEnd(long position, long duration, long opening, long ending) {
        if (position < 0 || duration <= 0) return false;
        long end = ending > 0 && ending < duration && opening < duration - ending ? duration - ending : duration;
        return position < end && end - position <= 120_000;
    }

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
