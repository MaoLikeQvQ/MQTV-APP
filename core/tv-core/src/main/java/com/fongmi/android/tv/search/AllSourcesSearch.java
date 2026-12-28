package com.fongmi.android.tv.search;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.Task;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

/** Searches only the latest successful selected subscription snapshot. */
public final class AllSourcesSearch implements AutoCloseable {
    private final SearchSession<Site, Result> nodes;
    private final Set<String> identities = new HashSet<>();
    private final Future<?> bootstrap;
    private volatile boolean closed;
    private final boolean refresh;

    public AllSourcesSearch(String keyword, SearchSession.Listener<Site, Result> listener) {
        this(keyword, false, listener);
    }

    public AllSourcesSearch(String keyword, boolean refresh, SearchSession.Listener<Site, Result> listener) {
        this.refresh = refresh;
        android.app.ActivityManager manager = App.get().getSystemService(android.app.ActivityManager.class);
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        int concurrency = SearchConcurrency.select(Runtime.getRuntime().availableProcessors(),
                memory.totalMem / 1048576, memory.availMem / 1048576,
                Runtime.getRuntime().maxMemory() / 1048576, manager.isLowRamDevice(), memory.lowMemory);
        android.util.Log.d("AllSourcesSearch", "Search concurrency=" + concurrency);
        nodes = new SearchSession<>(concurrency, 15000, App::post, listener);
        long generation = VodSubscriptions.revision();
        bootstrap = Task.submitLarge(() -> {
            List<Site> available = SearchSources.initialSites();
            App.post(() -> {
                if (closed) return;
                if (generation == VodSubscriptions.revision()) add(available, keyword);
                nodes.finishDiscovery();
            });
        });
    }

    private void add(List<Site> sites, String keyword) {
        if (closed) return;
        List<Site> fresh = new ArrayList<>();
        for (Site site : sites) {
            if (site.isSearchable() && !site.isEmpty() && !site.getApi().isEmpty()
                    && identities.add(SearchSources.identity(site))) fresh.add(site);
        }
        nodes.add(SourcePerformance.prioritize(fresh), site -> new SearchResultCache.Request(site, keyword, refresh));
    }

    @Override public void close() {
        closed = true;
        bootstrap.cancel(true);
        nodes.close();
    }
}
