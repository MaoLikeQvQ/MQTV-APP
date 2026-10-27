package com.fongmi.android.tv.api.config;

import com.fongmi.android.tv.bean.Config;
import com.github.catvod.utils.Prefers;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Refresh configuration snapshots without selecting a different home subscription. */
public final class ResourceUpdates {
    public static final String URL = "http://tvadmin.maolike.cn/api/resources";
    public static final long INTERVAL = TimeUnit.DAYS.toMillis(7);
    private static final String LAST = "resource_pool_update_success";
    private static final String PERIOD = "resource_pool_update_days";
    private static final String RESULT = "resource_pool_update_result";
    private static final AtomicBoolean running = new AtomicBoolean();

    private ResourceUpdates() {}
    public static long lastUpdated() { return Prefers.getLong(LAST); }
    public static int lastResult() { return Prefers.getInt(RESULT, lastUpdated() > 0 ? 1 : 0); }
    public static int intervalDays() { return Prefers.getInt(PERIOD, 7); }
    public static long intervalMillis() { return TimeUnit.DAYS.toMillis(intervalDays()); }
    public static boolean autoEnabled() { return intervalDays() > 0; }
    public static void setIntervalDays(int days) {
        if (days != 0 && days != 1 && days != 3 && days != 7 && days != 30) throw new IllegalArgumentException("Invalid resource update period");
        Prefers.put(PERIOD, days);
    }
    public static boolean isRunning() { return running.get(); }
    public static boolean isDue() { return autoEnabled() && System.currentTimeMillis() - lastUpdated() >= intervalMillis(); }
    public record Outcome(int updated, int failed) {}

    public static void ensureAvailable() throws Exception {
        Config config = Config.find(URL, "聚合搜索资源", 0);
        if (config.getJson() != null && !config.getJson().isEmpty()) return;
        synchronized (ResourceUpdates.class) {
            config = Config.find(URL, "聚合搜索资源", 0);
            if (config.getJson() == null || config.getJson().isEmpty()) refresh();
        }
    }

    public static synchronized Outcome refresh() throws Exception {
        if (!running.compareAndSet(false, true)) throw new IllegalStateException("Resource update already running");
        try {
            Config config = Config.find(URL, "聚合搜索资源", 0);
            // Save a search snapshot without changing the selected home subscription.
            SearchSources.refresh(config, "resource-update");
            Prefers.put(LAST, System.currentTimeMillis());
            Prefers.put(RESULT, 1);
            return new Outcome(1, 0);
        } catch (Exception e) {
            Prefers.put(RESULT, -1);
            throw e;
        } finally {
            running.set(false);
        }
    }
}
