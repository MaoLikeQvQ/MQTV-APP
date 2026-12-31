package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.search.AllSourcesSearch;
import com.fongmi.android.tv.search.MobileSearchTask;
import com.fongmi.android.tv.search.SearchSession;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Disposable emulator only. Run tools/all-search-probe/fixture_server.py and reverse port 18746.
 * The fixture phase selects /warehouse. Restart, live (local sample) and audit reuse that selection.
 */
public class AllSearchProbe extends Instrumentation {
    private static final String BASE = "http://127.0.0.1:18746";
    private static final String WAREHOUSE = BASE + "/warehouse";
    private final Bundle report = new Bundle();
    private Bundle args;

    @Override public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        args = bundle == null ? new Bundle() : bundle;
        start();
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private File file(String name) {
        return new File(getTargetContext().getFilesDir(), name);
    }

    private void prepareFixture() throws Exception {
        require(WAREHOUSE.equals(Config.vod().getUrl()), "first select /warehouse with phase fixture");
        VodSubscriptions.prepare();
        require(SearchSources.initialSites().size() == 104, "unexpected selected pool");
        for (Site site : SearchSources.initialSites())
            require(site.getApi().startsWith(BASE + "/cms/"), "non-fixture site found");
    }

    private void fixture() throws Exception {
        require(Config.vod().isEmpty() || WAREHOUSE.equals(Config.vod().getUrl()), "use a disposable emulator");
        VodSubscriptions.save(0, WAREHOUSE, "Fixture warehouse");
        prepareFixture();
        int cid = VodConfig.getCid();
        String homeKey = VodConfig.get().getHome().getKey();
        require(VodConfig.get().getHome().getApi().equals(BASE + "/cms/home"), "wrong initial home");
        try {
            VodSubscriptions.save(0, BASE + "/cycle", "Cycle");
            throw new AssertionError("recursive warehouse accepted");
        } catch (IOException expected) {
            require(VodConfig.getCid() == cid, "invalid depot replaced selected subscription");
        }

        Set<String> apis = ConcurrentHashMap.newKeySet();
        Set<String> keys = ConcurrentHashMap.newKeySet();
        CountDownLatch done = new CountDownLatch(1);
        int[] totals = new int[3];
        try (AllSourcesSearch search = new AllSourcesSearch("龙餐馆", true, new SearchSession.Listener<>() {
            @Override public void onResult(Site site, Result result) {
                if (result.getList().isEmpty() || VodConfig.get().getSite(site.getKey()).isEmpty()) return;
                apis.add(site.getApi());
                keys.add(site.getKey());
            }

            @Override public void onProgress(int finished, int total, int failed, boolean discovering) {
                if (discovering || finished != total) return;
                totals[0] = finished;
                totals[1] = total;
                totals[2] = failed;
                done.countDown();
            }
        })) {
            require(done.await(40, TimeUnit.SECONDS), "search incomplete");
        }
        require(totals[1] == 103 && totals[2] == 0, "expected 103 searchable nodes " + Arrays.toString(totals));
        require(apis.size() == 103 && keys.size() == 103, "missing or duplicated search nodes");
        require(!apis.contains(BASE + "/cms/disabled"), "disabled source searched");

        Site extra = keys.stream().map(key -> VodConfig.get().getSite(key))
                .filter(site -> site.getApi().endsWith("/extra")).findFirst().orElseThrow();
        require(keys.contains(homeKey) && !extra.getKey().equals(homeKey), "same-key repository collision");
        require(SearchSources.context(homeKey).getFlags().contains("homeflag"), "wrong home rules");
        verifyExtra(extra.getKey());
        require(VodConfig.getCid() == cid && VodConfig.get().getHome().getKey().equals(homeKey)
                && WAREHOUSE.equals(Config.vod().getUrl()), "search changed selection");
        Files.writeString(file("search-key.txt").toPath(), extra.getKey());
        report.putInt("searchedNodes", totals[1]);
        report.putInt("failedNodes", totals[2]);
        report.putBoolean("dedupAndDisabled", true);
        report.putBoolean("nestedDepotAndCycle", true);
        report.putBoolean("externalDetailAndPlayUrl", true);
        report.putBoolean("homeAndCidUnchanged", true);
    }

    private void verifyExtra(String key) throws Exception {
        Site site = VodConfig.get().getSite(key);
        require(site.getApi().equals(BASE + "/cms/extra"), "wrong child site");
        var owner = SearchSources.context(key);
        require(owner.getFlags().contains("extraflag"), "wrong child rules");
        require(!SiteApi.detailContent(key, "hit").getVod().getFlags().isEmpty(), "detail episodes missing");
        Result playback = SiteApi.playerContent(key, "direct", BASE + "/fixture.mp4");
        require(!playback.getUrl().isEmpty() && playback.getPlaybackClient() == owner.httpClient(),
                "playback lost child ownership");
    }

    private void restored() throws Exception {
        prepareFixture();
        verifyExtra(Files.readString(file("search-key.txt").toPath()));
        report.putBoolean("restartSourceIdentity", true);
    }

    /** Preserve the old phase name without choosing or contacting an external provider. */
    private void sample() throws Exception {
        prepareFixture();
        for (String word : List.of("龙餐馆", "测试样片")) {
            Site site = VodConfig.get().getHome();
            Result result = new MobileSearchTask(site, word).call();
            require(!result.getList().isEmpty(), "sample returned no results");
            var hit = result.getList().get(0);
            require(hit.getName().contains(word), "unrelated sample");
            require(!SiteApi.detailContent(site.getKey(), hit.getId()).getVod().getFlags().isEmpty(),
                    "sample detail has no episodes");
            report.putString(word, hit.getName());
        }
    }

    private void audit() throws Exception {
        prepareFixture();
        String word = args.getString("keyword", "龙餐馆");
        List<Site> sites = SearchSources.initialSites().stream().filter(Site::isSearchable).toList();
        Map<String, JsonObject> rows = new ConcurrentHashMap<>();
        CountDownLatch done = new CountDownLatch(1);
        SearchSession<Site, Result> session = new SearchSession<>(32, 15000, Runnable::run,
                new SearchSession.Listener<>() {
                    @Override public void onResult(Site site, Result result) {}
                    @Override public void onProgress(int finished, int total, int failed, boolean discovering) {
                        if (finished % 20 == 0) {
                            try { writeRows("keyword-progress.jsonl", rows); }
                            catch (IOException ignored) { /* Final report is written below. */ }
                        }
                        if (!discovering && finished == total) done.countDown();
                    }
                });
        boolean complete;
        try {
            session.add(sites, site -> auditTask(site, word, rows));
            session.finishDiscovery();
            complete = done.await(900, TimeUnit.SECONDS);
        } finally {
            session.close();
        }
        for (JsonObject row : rows.values()) synchronized (row) {
            if ("running".equals(row.get("status").getAsString())) row.addProperty("status", "timeout");
        }
        writeRows("keyword-audit.jsonl", rows);
        report.putInt("sources", sites.size());
        report.putBoolean("complete", complete);
        require(complete && rows.size() == sites.size(), "incomplete audit");
    }

    private Callable<Result> auditTask(Site site, String word, Map<String, JsonObject> rows) {
        JsonObject row = new JsonObject();
        row.addProperty("key", site.getKey());
        row.addProperty("name", site.getName());
        row.addProperty("api", site.getApi());
        row.addProperty("type", site.getType());
        row.addProperty("status", "queued");
        rows.put(site.getKey(), row);
        return () -> {
            long start = System.currentTimeMillis();
            synchronized (row) { row.addProperty("status", "running"); }
            try {
                Result result = new MobileSearchTask(site, word).call();
                synchronized (row) {
                    row.addProperty("status", result.getList().isEmpty() ? "empty" : "results");
                    row.addProperty("count", result.getList().size());
                    JsonArray titles = new JsonArray();
                    for (var item : result.getList()) titles.add(item.getName());
                    row.add("titles", titles);
                }
                return result;
            } catch (Exception error) {
                synchronized (row) {
                    row.addProperty("status", "error");
                    row.addProperty("error", error.getClass().getSimpleName());
                }
                throw error;
            } finally {
                synchronized (row) { row.addProperty("elapsedMs", System.currentTimeMillis() - start); }
            }
        };
    }

    private synchronized void writeRows(String name, Map<String, JsonObject> rows) throws IOException {
        try (FileWriter writer = new FileWriter(file(name))) {
            for (JsonObject row : rows.values()) synchronized (row) { writer.write(row + "\n"); }
        }
    }

    @Override public void onStart() {
        try {
            switch (args.getString("phase", "fixture")) {
                case "fixture" -> fixture();
                case "audit" -> audit();
                case "restart" -> restored();
                case "live" -> sample();
                default -> throw new IllegalArgumentException("unknown phase");
            }
            report.putString("result", "PASS");
        } catch (Throwable failure) {
            report.putString("result", "FAIL");
            report.putString("error", failure.toString());
        } finally {
            finish(0, report);
        }
    }
}
