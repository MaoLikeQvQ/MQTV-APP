"""Offline policy regression: execute production ResourceUpdates with isolated storage/network doubles."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class ResourceUpdatesTest(unittest.TestCase):
    def test_period_persistence_failure_and_bootstrap(self):
        sources = {
            "android/content/Context.java": """
package android.content;
public class Context {
    public final android.app.job.JobScheduler scheduler = new android.app.job.JobScheduler();
    public <T> T getSystemService(Class<T> type) { return type.cast(scheduler); }
}
""",
            "android/content/ComponentName.java": """
package android.content;
public class ComponentName { public ComponentName(Context context, Class<?> type) { } }
""",
            "android/app/job/JobInfo.java": """
package android.app.job;
public class JobInfo {
    public static final int NETWORK_TYPE_ANY = 1;
    private long interval;
    private boolean persisted;
    private int network;
    public long getIntervalMillis() { return interval; }
    public boolean isPersisted() { return persisted; }
    public int getNetworkType() { return network; }
    public static class Builder {
        private final JobInfo job = new JobInfo();
        public Builder(int id, android.content.ComponentName component) { }
        public Builder setPeriodic(long interval) { job.interval = interval; return this; }
        public Builder setPersisted(boolean value) { job.persisted = value; return this; }
        public Builder setRequiredNetworkType(int value) { job.network = value; return this; }
        public JobInfo build() { return job; }
    }
}
""",
            "android/app/job/JobScheduler.java": """
package android.app.job;
public class JobScheduler {
    public static final int RESULT_SUCCESS = 1;
    private JobInfo job;
    public JobInfo getPendingJob(int id) { return job; }
    public int schedule(JobInfo value) { job = value; return RESULT_SUCCESS; }
    public void cancel(int id) { job = null; }
}
""",
            "android/app/job/JobParameters.java": """
package android.app.job;
public class JobParameters { }
""",
            "android/app/job/JobService.java": """
package android.app.job;
public abstract class JobService {
    public abstract boolean onStartJob(JobParameters params);
    public abstract boolean onStopJob(JobParameters params);
    public void jobFinished(JobParameters params, boolean retry) { }
}
""",
            "android/util/Log.java": """
package android.util;
public class Log {
    public static int w(String tag, String message) { return 0; }
    public static int w(String tag, String message, Throwable error) { return 0; }
}
""",
            "com/fongmi/android/tv/utils/Task.java": """
package com.fongmi.android.tv.utils;
public class Task {
    public static java.util.concurrent.Future<?> submit(Runnable task) {
        var future = new java.util.concurrent.FutureTask<Void>(task, null);
        future.run();
        return future;
    }
}
""",
            "com/github/catvod/utils/Prefers.java": """
package com.github.catvod.utils;
public class Prefers {
    private static final java.util.Map<String, Number> values = new java.util.concurrent.ConcurrentHashMap<>();
    public static long getLong(String key) { return values.getOrDefault(key, 0).longValue(); }
    public static int getInt(String key, int fallback) { return values.getOrDefault(key, fallback).intValue(); }
    public static void put(String key, Object value) { values.put(key, (Number) value); }
}
""",
            "com/fongmi/android/tv/bean/Config.java": """
package com.fongmi.android.tv.bean;
public class Config {
    public static volatile String snapshot = "";
    public static Config find(String url, String name, int type) { return new Config(); }
    public String getJson() { return snapshot; }
}
""",
            "com/fongmi/android/tv/api/config/SearchSources.java": """
package com.fongmi.android.tv.api.config;
public class SearchSources {
    public static int requests;
    public static volatile boolean fail;
    public static volatile java.util.concurrent.CountDownLatch started, release;
    public static void refresh(com.fongmi.android.tv.bean.Config config, String tag) throws Exception {
        requests++;
        if (started != null) { started.countDown(); release.await(); }
        if (fail) throw new java.io.IOException("simulated unavailable server");
        com.fongmi.android.tv.bean.Config.snapshot = "saved resource snapshot " + requests;
    }
}
""",
            "ResourceUpdatesTest.java": """
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Config;
import com.github.catvod.utils.Prefers;
import com.fongmi.android.tv.api.ResourceUpdateJob;
import java.util.concurrent.*;
public class ResourceUpdatesTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        check(ResourceUpdates.intervalDays() == 7 && ResourceUpdates.isDue(), "default seven-day update");
        ResourceUpdates.setIntervalDays(0);
        check(!ResourceUpdates.autoEnabled() && !ResourceUpdates.isDue(), "disabled update must not run");
        ResourceUpdates.ensureAvailable();
        check(SearchSources.requests == 1 && !Config.snapshot.isEmpty(), "bootstrap works with auto disabled");
        ResourceUpdates.ensureAvailable();
        check(SearchSources.requests == 1, "cached launch must not download sources");
        ResourceUpdates.refresh();
        check(SearchSources.requests == 2 && ResourceUpdates.lastResult() == 1, "manual update works when disabled");
        long successful = ResourceUpdates.lastUpdated();
        String saved = Config.snapshot;
        SearchSources.fail = true;
        try { ResourceUpdates.refresh(); throw new AssertionError("failure swallowed"); }
        catch (java.io.IOException expected) { }
        check(Config.snapshot.equals(saved), "failed update must retain snapshot");
        check(ResourceUpdates.lastUpdated() == successful && ResourceUpdates.lastResult() == -1,
                "failure must not advance successful timestamp");
        check(!ResourceUpdates.isRunning(), "failure must release running state");
        SearchSources.fail = false;
        for (int days : new int[] {1, 3, 7, 30}) {
            ResourceUpdates.setIntervalDays(days);
            check(ResourceUpdates.intervalMillis() == TimeUnit.DAYS.toMillis(days), "configured duration");
            Prefers.put("resource_pool_update_success", System.currentTimeMillis() - TimeUnit.HOURS.toMillis(12));
            check(!ResourceUpdates.isDue(), "must not refresh before period");
            Prefers.put("resource_pool_update_success", System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days) - 1000);
            check(ResourceUpdates.isDue(), "must refresh after period");
        }
        try { ResourceUpdates.setIntervalDays(-1); throw new AssertionError("invalid period accepted"); }
        catch (IllegalArgumentException expected) { }
        var context = new android.content.Context();
        ResourceUpdateJob.schedule(context);
        var job = context.scheduler.getPendingJob(7001);
        check(job != null && job.getIntervalMillis() == TimeUnit.DAYS.toMillis(30)
                && job.isPersisted() && job.getNetworkType() == 1, "persistent network-constrained schedule");
        ResourceUpdates.setIntervalDays(1);
        ResourceUpdateJob.schedule(context);
        check(context.scheduler.getPendingJob(7001).getIntervalMillis() == TimeUnit.DAYS.toMillis(1),
                "existing schedule must adopt changed period");
        ResourceUpdates.setIntervalDays(0);
        ResourceUpdateJob.restartSchedule(context);
        check(context.scheduler.getPendingJob(7001) == null, "disabled schedule must be removed");
        int skipped = SearchSources.requests;
        new ResourceUpdateJob().onStartJob(new android.app.job.JobParameters());
        check(SearchSources.requests == skipped, "disabled queued job must not update");
        Config.snapshot = "";
        int before = SearchSources.requests;
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            var jobs = executor.invokeAll(java.util.Collections.nCopies(4,
                    (Callable<Void>) () -> { ResourceUpdates.ensureAvailable(); return null; }));
            for (var task : jobs) task.get();
            check(SearchSources.requests == before + 1, "concurrent cold tabs must share one download");
            SearchSources.started = new CountDownLatch(1);
            SearchSources.release = new CountDownLatch(1);
            Future<?> refresh = executor.submit(() -> {
                try { ResourceUpdates.refresh(); } catch (Exception e) { throw new RuntimeException(e); }
            });
            check(SearchSources.started.await(2, TimeUnit.SECONDS), "background update started");
            Future<?> read = executor.submit(() -> {
                try { ResourceUpdates.ensureAvailable(); } catch (Exception e) { throw new RuntimeException(e); }
            });
            read.get(1, TimeUnit.SECONDS);
            SearchSources.release.countDown();
            refresh.get(2, TimeUnit.SECONDS);
            check(ResourceUpdates.lastResult() == 1, "recovery records success");
        } finally {
            if (SearchSources.release != null) SearchSources.release.countDown();
            executor.shutdownNow();
        }
        System.out.println("PASS: periodic policy, manual override, saved snapshot, failure, concurrent bootstrap, nonblocking cached read");
    }
}
""",
        }
        with tempfile.TemporaryDirectory(prefix="tv-resource-updates-") as directory:
            folder = Path(directory)
            paths = []
            for name, source in sources.items():
                path = folder / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(source, encoding="utf-8")
                paths.append(str(path))
            java_home = os.environ.get("JAVA_HOME")
            javac = str(Path(java_home) / "bin/javac") if java_home else "javac"
            java = str(Path(java_home) / "bin/java") if java_home else "java"
            subprocess.run([javac, "-encoding", "UTF-8", "-d", directory, *paths,
                            str(ROOT / "app/src/main/java/com/fongmi/android/tv/api/config/ResourceUpdates.java"),
                            str(ROOT / "app/src/mobile/java/com/fongmi/android/tv/api/ResourceUpdateJob.java")],
                           check=True, text=True)
            result = subprocess.run([java, "-cp", directory, "ResourceUpdatesTest"],
                                    check=True, capture_output=True, text=True, timeout=15)
            self.assertIn("PASS:", result.stdout)


if __name__ == "__main__":
    unittest.main()
