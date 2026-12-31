package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.model.PageCache;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.webui.service.HomeRecommendations.Kind;
import com.fongmi.android.tv.utils.Task;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Use the chosen site's own categories. A partial feed need not implement four fixed channels. */
final class NativeHomeService {
    private final Map<String, String> types = new LinkedHashMap<>();
    private long revision = -1;
    private String preferredKey = "";
    private static final long HOME_TTL = TimeUnit.MINUTES.toMillis(30);
    private static final long CATEGORY_TTL = TimeUnit.HOURS.toMillis(6);
    private record Feed(Site site, Result metadata, long savedAt, boolean stale) {}
    private boolean privateFeed;
    private Feed feed;

    private boolean current(Site site) {
        return privateFeed == Setting.isIncognito() && revision == VodSubscriptions.revision() && preferredKey.equals(site.getKey());
    }

    private static boolean usable(Result result) {
        return !result.getList().isEmpty() || result.getTypes().stream().anyMatch(type ->
                !type.getTypeId().isBlank() && !type.getTypeName().isBlank());
    }

    private static boolean publicListing(Site site) {
        return !SourcePolicy.netdiskSource(site.getName(), site.getKey(), site.getApi());
    }

    private static String scope(Site site) {
        return VodConfig.get().getConfig().getTime() + ":" + SearchSources.identity(site);
    }

    private Feed restore(String key, boolean stale) {
        PageCache.Entry cached = PageCache.read(key);
        if (cached == null || !cached.fresh(stale ? PageCache.MAX_AGE : HOME_TTL)) return null;
        // The preferred site may have timed out. Categories belong to the actual provider.
        Site site = VodConfig.get().getSite(cached.origin());
        if (site.isEmpty() || site.isHide() || !publicListing(site)) return null;
        Result result = cached.result();
        try {
            if (!usable(result)) return null;
            site.filterHome(result);
            return usable(result) ? new Feed(site, result, cached.savedAt(), stale) : null;
        } catch (RuntimeException corrupt) {
            PageCache.remove(key);
            return null;
        }
    }

    private boolean usableCategory(Site site, PageCache.Entry cached, long ttl) {
        if (cached == null || !cached.fresh(ttl)) return false;
        try {
            return !site.filterListing(cached.result()).getList().isEmpty();
        } catch (RuntimeException corrupt) {
            return false;
        }
    }

    private Feed fetch(Site site) throws Exception {
        Result result = SiteApi.homeContent(site);
        if (!usable(result)) throw new IllegalArgumentException("首页暂时不可用");
        return new Feed(site, result, System.currentTimeMillis(), false);
    }

    private Feed loadFeed(Site preferred, long generation, boolean retry) throws Exception {
        // A temporary CMS fallback must not change the user’s preferred site.
        var candidates = new ArrayList<Callable<Feed>>();
        for (Site site : VodConfig.get().getSites()) {
            if (site.getKey().equals(preferred.getKey()) || site.isHide()) continue;
            if (site.getType() != 0 && site.getType() != 1) continue;
            candidates.add(() -> fetch(site));
            if (candidates.size() == 4) break;
        }
        if (retry || candidates.isEmpty()) {
            candidates.add(() -> fetch(preferred));
            try {
                return Task.largeExecutor().invokeAny(candidates, retry ? 6 : 10, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException unavailable) {
                if (unavailable.getCause() instanceof Error fatal) throw fatal;
                if (unavailable.getCause() instanceof InterruptedException cancelled) throw cancelled;
                throw new IllegalArgumentException("首页暂时不可用，请稍后重试", unavailable);
            }
        }

        // Give the preferred site a head start. If slow, it can still win while the CMS sites load.
        Future<Feed> primary = Task.largeExecutor().submit(() -> fetch(preferred));
        try {
            Exception failure;
            try {
                return primary.get(2500, TimeUnit.MILLISECONDS);
            } catch (TimeoutException slow) {
                candidates.add(primary::get);
                failure = new IllegalArgumentException("首页加载超时，请重试或切换站点");
            } catch (ExecutionException failed) {
                if (failed.getCause() instanceof Error fatal) throw fatal;
                if (failed.getCause() instanceof InterruptedException cancelled) throw cancelled;
                failure = failed.getCause() instanceof Exception e ? e : failed;
            }
            if (generation != VodSubscriptions.revision()) throw new IllegalArgumentException("订阅已切换");
            try {
                return Task.largeExecutor().invokeAny(candidates, 8, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException unavailable) {
                if (unavailable.getCause() instanceof Error fatal) throw fatal;
                if (unavailable.getCause() instanceof InterruptedException cancelled) throw cancelled;
                throw failure;
            }
        } finally {
            primary.cancel(true);
        }
    }

    private void checkSelection(Site site, long generation, boolean incognito) throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (generation != VodSubscriptions.revision() || incognito != Setting.isIncognito()
                || !site.getKey().equals(VodConfig.get().getHome().getKey()))
            throw new IllegalArgumentException("订阅已切换");
    }

    private Feed resolve(Site site, long generation, boolean incognito, boolean refresh) throws Exception {
        boolean cacheable = !incognito && publicListing(site);
        String key = "native-home-v1:" + scope(site);
        Feed cached = cacheable && !refresh ? restore(key, false) : null;
        if (cached != null) return cached;
        long started = System.nanoTime();
        Feed fresh;
        try {
            fresh = loadFeed(site, generation, false);
        } catch (InterruptedException cancelled) {
            throw cancelled;
        } catch (Exception unavailable) {
            checkSelection(site, generation, incognito);
            // A failed request must never renew the age of a cached page.
            Feed previous = cacheable ? restore(key, true) : null;
            if (previous != null) return previous;
            // Space out immediate failures without delaying an already slow response.
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            if (elapsed < 600) TimeUnit.MILLISECONDS.sleep(600 - elapsed);
            checkSelection(site, generation, incognito);
            fresh = loadFeed(site, generation, true);
        }
        checkSelection(site, generation, incognito);
        if (cacheable && publicListing(fresh.site()))
            PageCache.write(key, fresh.metadata(), -1, fresh.site().getKey());
        return fresh;
    }

    JSONArray channels() throws Exception {
        JSONArray result = new JSONArray();
        Site home = VodConfig.get().getHome();
        if (home.isEmpty()) return result;
        result.put(new JSONObject().put("id", "recommend").put("name", "推荐"));
        if (current(home)) {
            for (var type : types.entrySet())
                result.put(new JSONObject().put("id", "category:" + type.getKey()).put("name", type.getValue()));
        }
        return result;
    }

    JSONObject load(JSONObject params, NativeVideoMapper mapper) throws Exception {
        Site site = VodConfig.get().getHome();
        if (site.isEmpty()) throw new IllegalArgumentException("当前订阅暂无可用站点");
        String channel = NativeAppInput.text(params.opt("channel"), "channel", 1024);
        int page = params.has("page") ? NativeAppInput.integer(params.opt("page"), "page", 1, 10000) : 1;
        boolean refresh = params.has("refresh") && NativeAppInput.bool(params.opt("refresh"), "refresh");
        boolean recommend = channel.equals("recommend");
        boolean incognito = Setting.isIncognito();
        long age = feed == null ? -1 : System.currentTimeMillis() - feed.savedAt();
        if (!current(site) || age < 0 || (recommend && (refresh || age >= HOME_TTL))) {
            long generation = VodSubscriptions.revision();
            Feed fresh = resolve(site, generation, incognito, refresh && recommend);
            checkSelection(site, generation, incognito);
            privateFeed = incognito;
            types.clear();
            for (var category : fresh.metadata().getTypes()) {
                if (!category.getTypeId().isBlank() && !category.getTypeName().isBlank())
                    types.put(category.getTypeId(), category.getTypeName());
            }
            feed = fresh;
            revision = generation;
            preferredKey = site.getKey();
        }
        JSONObject result = new JSONObject().put("channels", channels()).put("page", page)
                .put("homeSiteKey", feed.site().getKey());
        if (recommend) return recommendations(result, site, mapper, refresh);

        String category = channel.startsWith("category:") ? channel.substring(9) : "";
        if (!types.containsKey(category)) throw new IllegalArgumentException("该分类已失效，请返回首页");
        CategoryPage content = categoryPage(feed, category, page, refresh, false);
        if (!current(site)) throw new IllegalArgumentException("订阅已切换");
        return result.put("items", videos(content.result().getList(), mapper))
                .put("expiresAt", content.savedAt() + CATEGORY_TTL)
                .put("pageCount", content.result().getPageCount()).put("message", content.result().getMsg());
    }

    private JSONArray videos(Iterable<Vod> items, NativeVideoMapper mapper) throws Exception {
        JSONArray videos = new JSONArray();
        for (Vod item : items) videos.put(mapper.video(item, feed.site().getKey()));
        return videos;
    }

    private record CategoryPage(Result result, long savedAt) {}

    private CategoryPage categoryPage(Feed source, String category, int page, boolean refresh, boolean recommendation) throws Exception {
        Site site = source.site();
        String key = "native-category-v1:" + scope(site) + ":" + page + ":" + category;
        boolean cacheable = !Setting.isIncognito() && publicListing(site);
        boolean cachedOnly = source.stale() && recommendation;
        long ttl = recommendation ? HOME_TTL : CATEGORY_TTL;
        PageCache.Entry cached = cacheable && (!refresh || cachedOnly) ? PageCache.read(key) : null;
        if (usableCategory(site, cached, cachedOnly ? PageCache.MAX_AGE : ttl))
            return new CategoryPage(cached.result(), cached.savedAt());
        if (cachedOnly) return null;
        Result content = SiteApi.categoryContent(site.getKey(), category, Integer.toString(page), false, new HashMap<>());
        if (cacheable && !Thread.currentThread().isInterrupted() && current(VodConfig.get().getHome())
                && source == feed && !content.getList().isEmpty()) PageCache.write(key, content, -1, site.getKey());
        return new CategoryPage(content, System.currentTimeMillis());
    }

    private JSONObject recommendations(JSONObject result, Site preferred, NativeVideoMapper mapper, boolean refresh) throws Exception {
        Feed source = feed;
        HomeRecommendations selection = new HomeRecommendations(types);
        selection.add(source.metadata().getList(), null);
        Map<String, String> parents = new HashMap<>();
        for (var type : source.metadata().getTypes()) parents.put(type.getTypeId(), type.getParentId());
        record GroupPage(Kind kind, CategoryPage page) {}
        var requests = new ArrayList<Callable<GroupPage>>();
        for (Kind kind : Kind.values()) {
            for (String id : selection.categories(kind, parents)) {
                requests.add(() -> new GroupPage(kind, categoryPage(source, id, 1, refresh, true)));
            }
        }
        // A slow or unavailable category must not discard the other groups.
        var pages = Task.largeExecutor().invokeAll(requests, 3, TimeUnit.SECONDS);
        long expiresAt = source.savedAt() + HOME_TTL;
        for (var future : pages) {
            if (future.isCancelled()) continue;
            try {
                GroupPage group = future.get();
                if (group.page() == null) continue;
                selection.add(group.page().result().getList(), group.kind());
                expiresAt = Math.min(expiresAt, group.page().savedAt() + HOME_TTL);
            } catch (ExecutionException failure) {
                if (failure.getCause() instanceof Error fatal) throw fatal;
                if (failure.getCause() instanceof InterruptedException cancelled) throw cancelled;
            }
        }
        if (!current(preferred)) throw new IllegalArgumentException("订阅已切换");
        JSONArray featured = videos(selection.featured(), mapper);
        if (source.stale() && featured.length() == 0) throw new IllegalArgumentException("首页暂时不可用，请稍后重试");
        result.put("items", featured).put("stale", source.stale());
        JSONArray sections = new JSONArray();
        for (Kind kind : Kind.values()) {
            var items = selection.remaining(kind);
            if (!items.isEmpty()) sections.put(new JSONObject().put("title", kind.title).put("items", videos(items, mapper)));
        }
        return result.put("sections", sections).put("expiresAt", expiresAt)
                .put("pageCount", 1).put("message", source.metadata().getMsg());
    }
}
