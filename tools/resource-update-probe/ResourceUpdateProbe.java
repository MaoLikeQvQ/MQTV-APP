package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.app.job.JobScheduler;
import android.os.Bundle;
import com.fongmi.android.tv.api.ResourceUpdateJob;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.bean.Config;

public class ResourceUpdateProbe extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            com.fongmi.android.tv.api.BundledSources.seed();
            String selected = Config.vod().getUrl();
            SearchSources.ensureLoaded();
            var outcome = ResourceUpdates.refresh();
            check(outcome.updated() == 1 && outcome.failed() == 0, "resource API refresh failed");
            Config config = Config.find(ResourceUpdates.URL, 0);
            String cached = config.getJson();
            check(cached != null && cached.contains("sites"), "snapshot not persisted");
            var snapshot = com.google.gson.JsonParser.parseString(cached).getAsJsonObject();
            check(snapshot.getAsJsonArray("sites").size() > 0, "remote API returned no sites");
            var local = SearchSources.cachedOrRefresh(config, "cache-test");
            check(!local.sites().isEmpty(), "cached configuration unavailable");
            var initial = SearchSources.initialSites();
            check(local.sites().stream().allMatch(site -> initial.stream().anyMatch(item -> item.getKey().equals(site.getKey()))), "remote sites missing from aggregate search");
            check(initial.size() == local.sites().size(), "non-server sites mixed into search");
            String removedKey = local.sites().get(0).getKey();
            SearchSources.register(ResourceUpdates.URL, "{\"sites\":[]}", false);
            check(SearchSources.initialSites().isEmpty(), "empty server pool fell back to other sources");
            check(SearchSources.find(removedKey).isEmpty(), "removed server source still registered");
            SearchSources.cachedOrRefresh(config, "restore-cache-test");
            check(SearchSources.initialSites().size() == local.sites().size(), "cached server pool not restored");
            check(java.util.Objects.equals(selected, Config.vod().getUrl()), "selected home changed");
            check("https://www.yingm.cc/dm/dm.json".equals(selected), "default anime URL changed");
            check(ResourceUpdates.lastUpdated() > 0, "successful update not recorded");
            report.putInt("remoteSites", snapshot.getAsJsonArray("sites").size());
            report.putInt("searchSites", local.sites().size());
            check(ResourceUpdates.INTERVAL == java.util.concurrent.TimeUnit.DAYS.toMillis(7), "wrong interval");
            ResourceUpdateJob.schedule(getTargetContext());
            var job = getTargetContext().getSystemService(JobScheduler.class).getPendingJob(7001);
            check(job != null && job.isPersisted() && job.getIntervalMillis() == ResourceUpdates.INTERVAL, "periodic job missing");
            report.putString("result", "PASS: resource API fetch, DB snapshot, cached read, aggregate search registration, server-only search, empty pool and removed sources, home unchanged, persistent seven-day job");
        } catch (Throwable e) { report.putString("result", "FAIL"); report.putString("error", e.toString()); }
        finish(0, report);
    }
}
