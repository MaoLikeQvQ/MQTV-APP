package com.fongmi.android.tv.search;

import android.util.AtomicFile;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.setting.Setting;
import com.github.catvod.utils.Crypto;
import com.github.catvod.utils.Trans;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/** Successful source searches survive process death; failed/canceled requests never replace them. */
public final class SearchResultCache {
    private static final int MAX_ENTRIES = 400;
    private static final long MAX_BYTES = 24L * 1024 * 1024;
    private static final long RESULT_AGE = TimeUnit.HOURS.toMillis(6);
    private static final long EMPTY_AGE = TimeUnit.MINUTES.toMillis(5);

    private SearchResultCache() {}

    private static File directory() {
        return new File(App.get().getCacheDir(), "mobile-search");
    }

    private static AtomicFile file(Site site, String keyword, String page) {
        String key = "v1:" + site.getKey() + ":" + SearchSources.identity(site) + ":" + Trans.t2s(keyword).trim() + ":" + page;
        return new AtomicFile(new File(directory(), Crypto.md5(key) + ".json"));
    }

    private static synchronized Result read(Site site, String keyword, String page) {
        if (Setting.isIncognito()) return null;
        try {
            JsonObject json = JsonParser.parseString(new String(file(site, keyword, page).readFully(), StandardCharsets.UTF_8)).getAsJsonObject();
            Result result = App.gson().fromJson(json.get("result"), Result.class);
            if (result == null) return null;
            long age = System.currentTimeMillis() - json.get("savedAt").getAsLong();
            if (age < 0 || age >= (result.getList().isEmpty() ? EMPTY_AGE : RESULT_AGE)) return null;
            // Site configuration is live; do not revive serialized runtime objects or renamed sites.
            for (Vod vod : result.getList()) vod.setSite(site);
            android.util.Log.d("SearchResultCache", "Disk cache hit " + site.getKey());
            return relevant(result, keyword);
        } catch (Exception e) {
            return null;
        }
    }

    private static Result relevant(Result result, String keyword) {
        // Apply on disk hits as well: older snapshots may contain a source's unrelated recommendations.
        result.setList(result.getList().stream().filter(vod ->
                TitleGroups.matchesKeyword(Trans.t2s(vod.getName()), Trans.t2s(keyword))).toList());
        return result;
    }

    private static synchronized void write(Site site, String keyword, String page, Result result) {
        if (Setting.isIncognito() || result == null || (result.getList().isEmpty() && !result.getMsg().isEmpty())) return;
        File folder = directory();
        if (!folder.exists() && !folder.mkdirs()) return;
        AtomicFile target = file(site, keyword, page);
        FileOutputStream stream = null;
        try {
            JsonObject json = new JsonObject();
            json.addProperty("savedAt", System.currentTimeMillis());
            json.add("result", App.gson().toJsonTree(result));
            stream = target.startWrite();
            stream.write(json.toString().getBytes(StandardCharsets.UTF_8));
            target.finishWrite(stream);
            File[] files = folder.listFiles((dir, name) -> name.endsWith(".json"));
            if (files == null) return;
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            long bytes = 0;
            for (File entry : files) bytes += entry.length();
            for (int i = 0; i < files.length && (files.length - i > MAX_ENTRIES || bytes > MAX_BYTES); i++) {
                bytes -= files[i].length();
                new AtomicFile(files[i]).delete();
            }
        } catch (Exception e) {
            if (stream != null) target.failWrite(stream);
            android.util.Log.w("SearchResultCache", "Cannot save search result", e);
        }
    }

    public static final class Request implements Callable<Result>, SearchCoordinator.Cancellable {
        private final long generation = com.fongmi.android.tv.api.config.VodSubscriptions.revision();
        private final Site site;
        private final String keyword;
        private final String page;
        private final boolean refresh;
        private final boolean privateSession;
        private final MobileSearchTask request;
        private volatile boolean canceled;
        private volatile long networkStarted;
        private final java.util.concurrent.atomic.AtomicBoolean reported = new java.util.concurrent.atomic.AtomicBoolean();

        public Request(Site site, String keyword, boolean refresh) {
            this(site, keyword, "1", refresh);
        }

        public Request(Site site, String keyword, String page, boolean refresh) {
            this.site = site;
            this.page = page;
            this.keyword = keyword;
            this.refresh = refresh;
            this.privateSession = Setting.isIncognito();
            this.request = new MobileSearchTask(site, keyword, page);
        }

        @Override
        public Result call() throws Exception {
            if (canceled || generation != com.fongmi.android.tv.api.config.VodSubscriptions.revision() || Thread.currentThread().isInterrupted()) throw new InterruptedException("Search canceled");
            Result cached = refresh || privateSession ? null : read(site, keyword, page);
            if (cached != null) return cached;
            networkStarted = android.os.SystemClock.elapsedRealtime();
            try {
                Result result = request.call();
                if (generation != com.fongmi.android.tv.api.config.VodSubscriptions.revision())
                    throw new InterruptedException("Subscription changed");
                if (!privateSession && !canceled && !Thread.currentThread().isInterrupted()) {
                    boolean success = result != null && (result.getMsg().isEmpty() || !result.getList().isEmpty());
                    int returned = result == null ? 0 : result.getList().size();
                    int matched = result == null ? 0 : (int) result.getList().stream().filter(vod ->
                            TitleGroups.matchesKeyword(Trans.t2s(vod.getName()), Trans.t2s(keyword))).count();
                    report(success, returned, matched);
                }
                result = relevant(result, keyword);
                if (!privateSession && !canceled && !Thread.currentThread().isInterrupted()) write(site, keyword, page, result);
                return result;
            } catch (Exception e) {
                if (!privateSession && !canceled && !Thread.currentThread().isInterrupted() && !(e instanceof InterruptedException))
                    report(false, 0, 0);
                throw e;
            }
        }

        private void report(boolean success, int returned, int matched) {
            long start = networkStarted;
            if (!privateSession && start > 0 && reported.compareAndSet(false, true))
                SourcePerformance.record(site, android.os.SystemClock.elapsedRealtime() - start, success, returned, matched);
        }

        @Override
        public void timeout() {
            cancel();
            report(false, 0, 0);
        }

        @Override
        public void cancel() {
            canceled = true;
            request.cancel();
        }
    }
}
