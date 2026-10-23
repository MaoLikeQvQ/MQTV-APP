package com.fongmi.android.tv.search;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.Notify;
import com.github.catvod.net.OkHttp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

/** Searches only the latest successful server resource snapshot. */
public final class AllSourcesSearch implements AutoCloseable {
    private final SearchSession<Site, Result> nodes;
    private final SearchSession<Config, SearchSources.Discovery> subscriptions;
    private final Set<String> subscriptionUrls = new HashSet<>();
    private int subscriptionTotal;
    private boolean discoveryComplete;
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
        subscriptions = new SearchSession<>(1, 15000, App::post, new SearchSession.Listener<>() {
            @Override public void onResult(Config source, SearchSources.Discovery result) {
                add(result.sites(), keyword);
            }
            @Override public void onProgress(int finished, int total, int failed, boolean discovering) {
                if (!discoveryComplete && finished == subscriptionTotal) {
                    discoveryComplete = true;
                    subscriptions.finishDiscovery();
                    nodes.finishDiscovery();
                    if (failed > 0) Notify.show(R.string.phone_search_partial_sources);
                }
            }
        });
        bootstrap = Task.submitLarge(() -> {
            try {
                List<Config> configs = List.of(Config.find(ResourceUpdates.URL, "聚合搜索资源", 0));
                App.post(() -> {
                    if (closed) return;
                    discover(configs);
                    if (subscriptionTotal == 0) {
                        discoveryComplete = true;
                        subscriptions.finishDiscovery();
                        nodes.finishDiscovery();
                    }
                });
            } catch (Exception e) {
                android.util.Log.e("AllSourcesSearch", "Cannot prepare search sources", e);
                App.post(() -> {
                    if (!closed) {
                        Notify.show(R.string.phone_search_partial_sources);
                        nodes.finishDiscovery();
                    }
                });
            }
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

    private void discover(List<Config> configs) {
        List<Config> fresh = configs.stream().filter(config -> !config.isEmpty()
                && subscriptionUrls.add(config.getUrl())).toList();
        if (fresh.isEmpty()) return;
        subscriptionTotal += fresh.size();
        subscriptions.add(fresh, SubscriptionTask::new);
    }

    private static final class SubscriptionTask implements Callable<SearchSources.Discovery>, SearchCoordinator.Cancellable {
        private final String tag = "search-subscription-" + UUID.randomUUID();
        private final Config config;
        private volatile boolean canceled;
        SubscriptionTask(Config config) { this.config = config; }
        @Override public SearchSources.Discovery call() throws Exception {
            if (canceled) throw new InterruptedException();
            return SearchSources.cachedOrRefresh(config, tag);
        }
        @Override public void cancel() { canceled = true; OkHttp.cancel(tag); }
    }

    @Override public void close() {
        closed = true;
        bootstrap.cancel(true);
        subscriptions.close();
        nodes.close();
    }
}
