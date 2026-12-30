package com.fongmi.android.tv.search;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.Task;
import com.github.catvod.utils.Trans;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

/** Searches only the latest successful selected subscription snapshot. */
public final class AllSourcesSearch implements AutoCloseable {
    private final SearchSession<Site, Result> nodes;
    private final Future<?> bootstrap;
    private volatile boolean closed;
    private final boolean refresh;
    private final String prefix;
    private final AtomicInteger suggestions = new AtomicInteger();
    private volatile boolean matched;

    public AllSourcesSearch(String keyword, SearchSession.Listener<Site, Result> listener) {
        this(keyword, false, listener);
    }

    public AllSourcesSearch(String keyword, boolean refresh, SearchSession.Listener<Site, Result> listener) {
        this(keyword, refresh, false, listener);
    }

    public AllSourcesSearch(String keyword, boolean refresh, boolean suggest, SearchSession.Listener<Site, Result> listener) {
        this.refresh = refresh;
        prefix = suggest ? TitleGroups.suggestionPrefix(Trans.t2s(keyword)) : "";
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
            List<Site> available = searchableSites();
            App.post(() -> {
                if (closed) return;
                if (generation == VodSubscriptions.revision()) add(available, keyword);
                nodes.finishDiscovery();
            });
        });
    }

    private static List<Site> searchableSites() {
        Set<String> identities = new HashSet<>();
        List<Site> fresh = new ArrayList<>();
        for (Site site : SearchSources.initialSites()) {
            if (site.isSearchable() && !site.isEmpty() && !site.getApi().isEmpty()
                    && identities.add(SearchSources.identity(site))) fresh.add(site);
        }
        return SourcePerformance.prioritize(fresh);
    }

    /** Called on the bridge worker before creating a search session. No transport is started. */
    public static Map<Site, Result> cached(String keyword) throws InterruptedException {
        long generation = VodSubscriptions.revision();
        Map<Site, Result> hits = new LinkedHashMap<>();
        for (Site site : searchableSites()) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Search canceled");
            Result result = SearchResultCache.cachedFirstPage(site, keyword);
            if (result != null && !result.getList().isEmpty()) hits.put(site, result);
        }
        if (generation != VodSubscriptions.revision()) throw new InterruptedException("Subscription changed");
        return hits;
    }

    private void add(List<Site> sites, String keyword) {
        if (closed) return;
        nodes.add(sites, site -> prefix.isEmpty()
                ? new SearchResultCache.Request(site, keyword, refresh) : new Lookup(site, keyword));
    }

    // Both requests share the source's original deadline. Keep their disk cache keys independent.
    private final class Lookup implements Callable<Result>, SearchCoordinator.Cancellable {
        private final SearchResultCache.Request exact, related;
        private final String query;
        private volatile SearchResultCache.Request running;

        Lookup(Site site, String keyword) {
            query = Trans.t2s(keyword);
            running = exact = new SearchResultCache.Request(site, keyword, refresh);
            related = site.getType() == 0 || site.getType() == 1
                    ? new SearchResultCache.Request(site, prefix, refresh) : null;
        }

        @Override public Result call() throws Exception {
            Result result = exact.call();
            if (!result.getList().isEmpty()) matched = true;
            if (related == null || matched || closed || !result.getMsg().isEmpty()
                    || suggestions.incrementAndGet() > 2) return result;
            running = related;
            Result candidates = related.call();
            candidates.setList(candidates.getList().stream().filter(vod ->
                    TitleGroups.nearTitle(Trans.t2s(vod.getName()), query)).toList());
            if (!closed && !candidates.getList().isEmpty()) exact.rememberSuggestions(candidates);
            return candidates;
        }

        @Override public void cancel() { running.cancel(); }
        @Override public void timeout() { running.timeout(); }
    }

    @Override public void close() {
        closed = true;
        bootstrap.cancel(true);
        nodes.close();
    }
}
