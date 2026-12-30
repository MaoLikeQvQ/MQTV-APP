"""Offline policy regression: execute the production scheduler, coordinator and feed conversion with isolated storage and transport."""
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
    public static final int MODE_PRIVATE = 0;
    private final SharedPreferences preferences = new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name, int mode) { return preferences; }
    public final android.app.job.JobScheduler scheduler = new android.app.job.JobScheduler();
    public <T> T getSystemService(Class<T> type) { return type.cast(scheduler); }
}
""",
            "android/content/SharedPreferences.java": """
package android.content;
public class SharedPreferences {
    private final java.util.Map<String, String> entries = new java.util.HashMap<>();
    public String getString(String key, String fallback) { return entries.getOrDefault(key, fallback); }
    public SharedPreferences edit() { return this; }
    public SharedPreferences remove(String key) { entries.remove(key); return this; }
    public SharedPreferences putString(String key, String value) { entries.put(key, value); return this; }
    public void apply() {}
    public boolean commit() { return true; }
}
""",
            "com/fongmi/android/tv/App.java": """
package com.fongmi.android.tv;
public class App {
    private static final android.content.Context context = new android.content.Context();
    public static android.content.Context get() { return context; }
}
""",
            "com/fongmi/android/tv/api/netdisk/WoggSpider.java": """
package com.fongmi.android.tv.api.netdisk;
public class WoggSpider { public static boolean supports(String api) { return false; } }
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
    public static Prefers getPrefers() { return new Prefers(); }
    public Prefers edit() { return this; }
    public Prefers putLong(String key, long value) { values.put(key, value); return this; }
    public Prefers putInt(String key, int value) { values.put(key, value); return this; }
    public Prefers remove(String key) { values.remove(key); return this; }
    public void apply() {}
}
""",
            "com/fongmi/android/tv/bean/Config.java": """
package com.fongmi.android.tv.bean;
import com.fongmi.tv.core.SnapshotCodec;
import java.util.*;
public class Config {
    private static int next, current;
    private static final Map<Integer, Config> rows = new HashMap<>();
    private int id, type;
    private long time;
    private String url, json, name, home, parse;
    private Config copy() {
        Config copy = create(type).url(url).json(json).name(name);
        copy.id = id;
        copy.time = time;
        copy.home = home;
        copy.parse = parse;
        return copy;
    }
    public static Config create(int type) {
        Config config = new Config();
        config.type = type;
        return config;
    }
    public static Config find(int id) { return rows.containsKey(id) ? rows.get(id).copy() : null; }
    public static Config byUrl(String url, int type) {
        return rows.values().stream().filter(c -> type == c.type && url.equals(c.url))
                .map(Config::copy).findFirst().orElse(null);
    }
    public static Config vod() {
        Config selected = find(current);
        return selected == null || selected.type != 0 ? create(0) : selected;
    }
    public static void selectVod(Config config) { current = config.id; }
    public boolean isEmpty() { return url == null || url.isEmpty(); }
    public int getId() { return id; }
    public void setId(int value) { id = value; }
    public int getType() { return type; }
    public boolean metadataCleared() {
        return name == null && json == null && parse == null && home == null && time == 0;
    }
    public String getUrl() { return url; }
    public String snapshot() { return SnapshotCodec.decode(json); }
    public void storeSnapshot(String value) { json = SnapshotCodec.encode(value); }
    public Config url(String value) { url = value; return this; }
    public Config json(String value) { json = value; return this; }
    public Config name(String value) { name = value; return this; }
    public void setTime(long value) { time = value; }
    public void setHome(String value) { home = value; }
    public void setParse(String value) { parse = value; }
    public Config insert() {
        if (byUrl(url, type) != null) { id = -1; return this; }
        id = ++next;
        rows.put(id, copy());
        return this;
    }
    public void update() {
        Config conflict = byUrl(url, type);
        if (!rows.containsKey(id) || (conflict != null && conflict.id != id))
            throw new IllegalStateException("invalid update or conflicting address");
        rows.put(id, copy());
    }
}
""",
            "com/fongmi/android/tv/db/AppDatabase.java": """
package com.fongmi.android.tv.db;
import com.fongmi.android.tv.bean.Config;
public class AppDatabase {
    public static AppDatabase get() { return new AppDatabase(); }
    public AppDatabase getConfigDao() { return this; }
    public Config find(String url, int type) { return Config.byUrl(url, type); }
    public void update(java.util.List<Config> rows) { rows.forEach(Config::update); }
    public void runInTransaction(java.util.concurrent.Callable<Void> task) throws Exception { task.call(); }
}
""",
            "com/fongmi/android/tv/api/config/MobileHomeFeed.java": """
package com.fongmi.android.tv.api.config;
public class MobileHomeFeed { public static void invalidateRuntime() {} }
""",
            "com/fongmi/android/tv/api/config/feed/FeedHttp.java": """
package com.fongmi.android.tv.api.config.feed;
public record FeedHttp(String tag) {}
""",
            "com/fongmi/android/tv/api/config/VodConfig.java": """
package com.fongmi.android.tv.api.config;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.tv.core.feed.ResourceFeed;
import com.fongmi.android.tv.api.config.feed.PluginConsent;
import com.google.gson.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
public class VodConfig {
    private static final VodConfig instance = new VodConfig();
    public static final List<String> requests = new ArrayList<>();
    public static boolean fail;
    public static String plugin = "csp_Demo";
    private PluginConsent consent;
    public static int getCid() { return instance.active.getId(); }
    public PluginConsent pluginConsent() { return consent; }
    public static CountDownLatch started, release;
    private Config active = Config.create(0);
    public static VodConfig get() { return instance; }
    public VodConfig clear() { consent = null; active = Config.create(0); return this; }
    public void config(Config config) { active = config; }
    public Config getConfig() { return active; }
    public void applySnapshot(Config config, JsonObject snapshot) {
        active = config;
        consent = PluginConsent.read(config, snapshot);
    }
    public static JsonObject refreshSnapshot(Config config, com.fongmi.android.tv.api.config.feed.FeedHttp feed) throws Exception {
        JsonObject saved = config.snapshot() == null ? null : JsonParser.parseString(config.snapshot()).getAsJsonObject();
        return ResourceFeed.refresh(config.getUrl(), config.getUrl(), saved, (url, etag, remaining) -> {
            requests.add(url);
            if (started != null) { started.countDown(); release.await(); }
            if (fail) throw new java.io.IOException("simulated unavailable server");
            String data = "{sites:[{key:'demo',type:3,api:'" + plugin + "'},"
                    + "{key:'cms',type:1,api:'https://cms.example/list.json'}],version:" + requests.size() + "}";
            return new ResourceFeed.Response(url, "v" + requests.size(), data, data.length());
        });
    }
}
""",
            "ResourceUpdatesTest.java": """
import com.fongmi.android.tv.api.config.*;
import com.fongmi.android.tv.api.config.feed.PluginConsent;
import com.fongmi.android.tv.bean.Config;
import com.github.catvod.utils.Prefers;
import com.fongmi.android.tv.api.ResourceUpdateJob;
import java.util.concurrent.*;
import java.util.List;
public class ResourceUpdatesTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        var context = new android.content.Context();
        var job = new ResourceUpdateJob();
        var params = new android.app.job.JobParameters();
        var calls = VodConfig.requests;
        ResourceUpdates.ensureAvailable();
        ResourceUpdateJob.schedule(context);
        job.onStartJob(params);
        check(!ResourceUpdates.autoEnabled() && !ResourceUpdates.isDue(), "no subscription is a normal state");
        check(context.scheduler.getPendingJob(7001) == null, "no schedule before selection");
        check(ResourceUpdates.refresh().updated() == 0 && calls.isEmpty(), "unconfigured launch must stay offline");

        String a = "https://a.example/feed?p=1&p=2&v=%2B";
        String b = "https://b.example/feed";
        VodSubscriptions.save(0, a, "A");
        check(VodConfig.get().pluginConsent().allowed(), "new subscriptions enable plugins by default");
        int first = Config.vod().getId();
        String saved = Config.vod().snapshot();
        check(calls.equals(List.of(a)), "fetch only the selected address with its original parameters");
        check(ResourceUpdates.autoEnabled() && !ResourceUpdates.isDue(), "new snapshot must not be refreshed immediately");
        ResourceUpdateJob.schedule(context);
        var scheduled = context.scheduler.getPendingJob(7001);
        check(scheduled != null && scheduled.getIntervalMillis() == TimeUnit.DAYS.toMillis(7)
                && scheduled.isPersisted() && scheduled.getNetworkType() == 1, "persistent network-constrained schedule");
        job.onStartJob(params);
        VodSubscriptions.reset();
        ResourceUpdates.ensureAvailable();
        check(calls.size() == 1 && saved.equals(VodConfig.get().getConfig().snapshot()), "cold start restores the committed snapshot");

        var trust = VodConfig.get().pluginConsent();
        check(trust.allowed(), "cold start enables previously undecided plugins without a prompt");
        String digest = trust.manifest().digest();
        try { PluginConsent.decide(first, "obsolete", true); throw new AssertionError("accepted stale confirmation"); }
        catch (IllegalArgumentException expected) { }
        PluginConsent.decide(first, digest, false);
        check(VodConfig.get().pluginConsent().state().equals("denied"), "refusal persists independently of the snapshot");
        PluginConsent.decide(first, digest, true);
        VodSubscriptions.reset();
        VodSubscriptions.prepare();
        check(VodConfig.get().pluginConsent().allowed() && calls.size() == 1, "consent and bootstrap are offline");
        long successful = ResourceUpdates.lastUpdated();
        VodConfig.fail = true;
        try { ResourceUpdates.refresh(); throw new AssertionError("failure swallowed"); }
        catch (java.io.IOException expected) { }
        check(Config.vod().snapshot().equals(saved) && saved.equals(VodConfig.get().getConfig().snapshot()), "failed refresh keeps old snapshot");
        check(ResourceUpdates.lastUpdated() == successful && ResourceUpdates.lastResult() == -1, "failed attempt must retain success time");
        check(!ResourceUpdates.isRunning(), "failure releases refresh guard");
        try { VodSubscriptions.save(0, b, "B"); throw new AssertionError("bad subscription activated"); }
        catch (java.io.IOException expected) { }
        check(Config.vod().getId() == first && Config.byUrl(b, 0) == null, "invalid addition must not replace A");
        VodConfig.fail = false;
        VodSubscriptions.save(0, b, "B");
        int second = Config.vod().getId();
        check(VodConfig.get().pluginConsent().allowed(), "B independently defaults to enabled");
        try { PluginConsent.decide(first, digest, true); throw new AssertionError("inactive consent accepted"); }
        catch (IllegalArgumentException expected) { }
        check(ResourceUpdates.lastResult(first) == -1 && ResourceUpdates.lastResult(second) == 1, "per-subscription outcomes");
        Prefers.getPrefers().edit().putLong("vod.update.time." + second, System.currentTimeMillis() - TimeUnit.DAYS.toMillis(8)).apply();
        int before = calls.size();
        job.onStartJob(params);
        check(calls.size() == before + 1 && calls.get(before).equals(b), "overdue job fetches selected B only");
        check(!ResourceUpdates.isDue() && saved.equals(Config.find(first).snapshot()), "B refresh must not modify A");
        VodSubscriptions.activate(first);
        check(calls.size() == before + 1 && Config.vod().snapshot().equals(saved), "switch back to cached A without fetching");

        check(VodConfig.get().pluginConsent().allowed(), "unchanged active source restores its own choice");
        VodConfig.plugin = "csp_New";
        ResourceUpdates.refresh();
        check(VodConfig.get().pluginConsent().allowed(), "new plugin declarations are enabled on refresh");
        try { PluginConsent.decide(first, digest, true); throw new AssertionError("stale digest accepted"); }
        catch (IllegalArgumentException expected) { }
        PluginConsent.decide(first, VodConfig.get().pluginConsent().manifest().digest(), false);
        VodConfig.plugin = "csp_Demo";
        ResourceUpdates.refresh();
        check(!VodConfig.get().pluginConsent().allowed(), "a changed declaration cannot override manual disable");
        VodSubscriptions.activate(second);
        check(VodConfig.get().pluginConsent().allowed(), "disabling A leaves B enabled");
        VodSubscriptions.activate(first);
        check(!VodConfig.get().pluginConsent().allowed(), "switching subscriptions preserves manual disable");
        PluginConsent.decide(first, digest, true);
        ResourceUpdates.refresh();
        check(VodConfig.get().pluginConsent().allowed(), "unrelated version changes preserve permission");
        PluginConsent.decide(first, digest, false);
        check(!VodConfig.get().pluginConsent().allowed(), "revocation takes effect immediately");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            VodConfig.started = new CountDownLatch(1);
            VodConfig.release = new CountDownLatch(1);
            Future<?> update = executor.submit(ResourceUpdates::refresh);
            check(VodConfig.started.await(2, TimeUnit.SECONDS), "background refresh started");
            try { ResourceUpdates.refresh(); throw new AssertionError("duplicate refresh accepted"); }
            catch (IllegalStateException expected) { }
            VodConfig.release.countDown();
            update.get(2, TimeUnit.SECONDS);
            check(ResourceUpdates.lastResult() == 1 && !ResourceUpdates.isRunning(), "manual recovery completed");
        } finally {
            VodConfig.release.countDown();
            executor.shutdownNow();
        }
        PluginConsent.decide(first, digest, true);
        VodSubscriptions.remove(first);
        Config archived = Config.find(first);
        String fingerprint = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(a.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(archived.getType() == -1 && archived.getUrl().equals(fingerprint) && archived.metadataCleared(),
                "removal retains only the existing id and address digest");
        check(Config.byUrl(a, 0) == null, "dormant subscription is hidden");
        try { VodSubscriptions.activate(first); throw new AssertionError("dormant config activated"); }
        catch (IllegalArgumentException expected) { }
        ResourceUpdateJob.restartSchedule(context);
        before = calls.size();
        job.onStartJob(params);
        check(context.scheduler.getPendingJob(7001) == null && calls.size() == before,
                "removing active subscription cancels schedule and queued work");
        check(ResourceUpdates.lastUpdated(first) == 0 && ResourceUpdates.lastResult(first) == 0, "removed metadata cleared");
        check(Config.vod().isEmpty() && Config.find(second) != null, "do not silently activate another saved subscription");
        VodSubscriptions.activate(second);
        try { VodSubscriptions.save(second, a, "edit"); throw new AssertionError("edit merged different histories"); }
        catch (IllegalArgumentException expected) { }
        check(Config.find(second).getUrl().equals(b), "conflict cannot overwrite existing config");
        VodConfig.fail = true;
        try { VodSubscriptions.save(0, a, "retry"); throw new AssertionError("unvalidated restore"); }
        catch (java.io.IOException expected) { }
        check(Config.vod().getId() == second && Config.find(first).getType() == -1
                && Config.find(first).metadataCleared() && ResourceUpdates.lastResult(first) == 0,
                "failed restore leaves retained id and active selection intact");
        VodConfig.fail = false;
        VodSubscriptions.save(0, a + "&scope=other", "new");
        int other = Config.vod().getId();
        check(other != first && Config.find(first).getType() == -1, "different query must not recover old history");
        VodSubscriptions.save(0, a, "restored");
        check(Config.vod().getId() == first && Config.find(first).getType() == 0
                && Config.vod().getUrl().equals(a) && Config.vod().snapshot() != null,
                "revalidated exact address restores the id used by history and favorites");
        check(VodConfig.get().pluginConsent().allowed(), "re-added subscription uses the enabled default");
        VodSubscriptions.remove(other);
        check(Config.vod().getId() == first && Config.find(other).getType() == -1,
                "removing an inactive subscription must preserve active content");
        System.out.println("PASS: selected subscription, snapshots, failures, switching, scheduling, restoration and consent");
    }
}
""",
        }
        cached = Path.home() / ".gradle/caches/modules-2/files-2.1/com.google.code.gson/gson"
        gson = next(cached.glob("2.14.0/*/gson-2.14.0.jar"), None)
        if not gson:
            self.skipTest("No cached project Gson jar; run the Android build first")
        core = ROOT / "core/tv-core/src/main/java/com/fongmi/tv/core"
        config = ROOT / "core/tv-core/src/main/java/com/fongmi/android/tv/api/config"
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
            subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(gson), "-d", directory, *paths,
                            str(core / "SubscriptionAddress.java"), str(core / "SnapshotCodec.java"),
                            str(core / "feed/ResourceFeed.java"), str(config / "VodSubscriptions.java"),
                            str(core / "feed/PluginManifest.java"), str(config / "feed/PluginConsent.java"),
                            str(config / "ResourceUpdates.java"),
                            str(ROOT / "tools/tests/fixtures/com/fongmi/tv/core/TvCore.java"),
                            str(config.parent / "ResourceUpdateJob.java")],
                           check=True, text=True)
            result = subprocess.run([java, "-cp", f"{directory}{os.pathsep}{gson}", "ResourceUpdatesTest"],
                                    capture_output=True, text=True, timeout=15)
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            self.assertIn("PASS:", result.stdout)


if __name__ == "__main__":
    unittest.main()
