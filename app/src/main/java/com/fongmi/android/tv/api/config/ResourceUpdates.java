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
    private static final AtomicBoolean running = new AtomicBoolean();

    private ResourceUpdates() {}
    public static long lastUpdated() { return Prefers.getLong(LAST); }
    public static boolean isRunning() { return running.get(); }
    public static boolean isDue() { return System.currentTimeMillis() - lastUpdated() >= INTERVAL; }
    public record Outcome(int updated, int failed) {}

    public static Outcome refresh() throws Exception {
        if (!running.compareAndSet(false, true)) throw new IllegalStateException("Resource update already running");
        try {
            Config config = Config.find(URL, "聚合搜索资源", 0);
            // Save a search snapshot without changing the selected home subscription.
            SearchSources.refresh(config, "resource-update");
            Prefers.put(LAST, System.currentTimeMillis());
            return new Outcome(1, 0);
        } finally {
            running.set(false);
        }
    }
}
