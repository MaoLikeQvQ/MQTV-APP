package com.fongmi.android.tv.api.config;

import com.fongmi.android.tv.bean.Config;
import com.github.catvod.utils.Prefers;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** A periodic job may refresh only the user's currently selected VOD subscription. */
public final class ResourceUpdates {
    public static final long INTERVAL = TimeUnit.DAYS.toMillis(7);
    private static final String LAST = "vod.update.time.";
    private static final String RESULT = "vod.update.result.";
    private static final AtomicBoolean running = new AtomicBoolean();

    private ResourceUpdates() {}
    public static long lastUpdated(int id) { return Prefers.getLong(LAST + id); }
    public static long lastUpdated() { return lastUpdated(Config.vod().getId()); }
    public static int lastResult(int id) { return Prefers.getInt(RESULT + id, 0); }
    public static int lastResult() { return lastResult(Config.vod().getId()); }
    public static int intervalDays() { return 7; }
    public static long intervalMillis() { return INTERVAL; }
    public static boolean autoEnabled() { return !Config.vod().isEmpty(); }
    public static boolean isRunning() { return running.get(); }
    public static boolean isDue() { return autoEnabled() && System.currentTimeMillis() - lastUpdated() >= INTERVAL; }
    public record Outcome(int updated, int failed) {}

    static void record(int id, boolean success) {
        var edit = Prefers.getPrefers().edit().putInt(RESULT + id, success ? 1 : -1);
        if (success) edit.putLong(LAST + id, System.currentTimeMillis());
        edit.apply();
    }

    static void forget(int id) {
        Prefers.getPrefers().edit().remove(RESULT + id).remove(LAST + id).apply();
    }

    public static void ensureAvailable() throws Exception { VodSubscriptions.prepare(); }

    public static Outcome refresh() throws Exception {
        if (!running.compareAndSet(false, true)) throw new IllegalStateException("订阅正在刷新");
        try {
            synchronized (VodSubscriptions.class) {
                Config current = Config.vod();
                if (current.isEmpty()) return new Outcome(0, 0);
                VodSubscriptions.refresh(current.getId());
                return new Outcome(1, 0);
            }
        } finally {
            running.set(false);
        }
    }
}
