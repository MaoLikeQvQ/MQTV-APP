package com.fongmi.android.tv.api.config;

import android.util.AtomicFile;

import androidx.annotation.Keep;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.model.PageCache;
import com.github.catvod.utils.Prefers;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Legacy aggregate channels scoped to the active subscription. */
public final class MobileHomeFeed {
    public static final String PREFIX = "mobile_home:";
    private static final Pattern EXCLUDED = Pattern.compile("伦理|倫理|理论|理論|三级|三級|短剧|短劇|解说|解說|预告|預告|体育|體育");
    private static final java.util.concurrent.ExecutorService requests = Executors.newFixedThreadPool(4);
    private static final java.util.Map<String, Selection> selections = new java.util.concurrent.ConcurrentHashMap<>();
    public static void invalidateRuntime() { selections.clear(); }
    private record Selection(Site site, Result metadata, List<Class> categories, long checkedAt, long latency) {}

    // Gson reads this model reflectively. Keep its generic category type in release builds.
    // Alternate names restore selections written by the previous obfuscated 6.0.1 build.
    @Keep
    private record SavedSelection(
            @SerializedName(value = "siteKey", alternate = "c") String siteKey,
            @SerializedName(value = "identity", alternate = "h") String identity,
            @SerializedName(value = "categories", alternate = "i") List<Class> categories,
            @SerializedName(value = "checkedAt", alternate = "j") long checkedAt,
            @SerializedName(value = "latency", alternate = "k") long latency) {}

    private static Selection restore(String channel, List<Site> sites) {
        try {
            SavedSelection saved = App.gson().fromJson(Prefers.getString("mobile_home_selection_v2:" + VodConfig.getCid() + ":" + channel), SavedSelection.class);
            if (saved == null || saved.categories() == null || saved.categories().isEmpty()) return null;
            for (Site site : sites) {
                if (site.getKey().equals(saved.siteKey()) && SearchSources.identity(site).equals(saved.identity()))
                    return new Selection(site, null, saved.categories(), saved.checkedAt(), saved.latency());
            }
        } catch (Exception e) {
            android.util.Log.w("MobileHomeFeed", "Cannot restore channel selection", e);
        }
        return null;
    }

    private static void save(String channel, Selection selected) {
        Prefers.put("mobile_home_selection_v2:" + VodConfig.getCid() + ":" + channel, App.gson().toJson(new SavedSelection(
                selected.site().getKey(), SearchSources.identity(selected.site()), selected.categories(),
                selected.checkedAt(), selected.latency())));
    }

    private static String cacheKey(String channel, String page, Selection selected) {
        return cacheKey(channel, page, selected, "");
    }

    private static String cacheKey(String channel, String page, Selection selected, String animeCategory) {
        return "mobile-home-v2:" + channel + ":" + page + ":" + selected.site().getKey() + ":"
                + SearchSources.identity(selected.site()) + ":" + App.gson().toJson(selected.categories()) + (animeCategory.isEmpty() ? "" : ":category:" + animeCategory);
    }

    /** First pages are startup snapshots, independent of evictable page/image caches. */
    private static AtomicFile snapshotFile(String channel) {
        return new AtomicFile(new File(new File(App.get().getFilesDir(), "mobile-home"),
                com.github.catvod.utils.Crypto.md5(VodConfig.getCid() + ":" + channel) + ".json"));
    }

    private static Result readSnapshot(String channel, Selection selected) {
        try {
            JsonObject json = com.google.gson.JsonParser.parseString(new String(snapshotFile(channel).readFully(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (!cacheKey(channel, "1", selected).equals(json.get("identity").getAsString())) return null;
            Result result = App.gson().fromJson(json.get("result"), Result.class);
            if (result == null || result.getList().isEmpty()) return null;
            for (Vod vod : result.getList()) vod.setSite(selected.site());
            return result;
        } catch (Exception e) {
            return null;
        }
    }

    private static void saveSnapshot(String channel, Selection selected, Result result) throws IOException {
        File directory = new File(App.get().getFilesDir(), "mobile-home");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Cannot create home snapshot directory");
        JsonObject json = new JsonObject();
        json.addProperty("identity", cacheKey(channel, "1", selected));
        json.add("result", App.gson().toJsonTree(result));
        AtomicFile target = snapshotFile(channel);
        java.io.FileOutputStream stream = null;
        try {
            stream = target.startWrite();
            stream.write(json.toString().getBytes(StandardCharsets.UTF_8));
            target.finishWrite(stream);
        } catch (IOException e) {
            if (stream != null) target.failWrite(stream);
            throw e;
        }
    }

    public interface InitializationProgress {
        void channel(int completed, int total, String name);
    }

    public static boolean initialized() {
        if (!Prefers.getBoolean("mobile_home_initialized_v2:" + VodConfig.getCid())) return false;
        List<Site> sites = SearchSources.initialSites();
        for (Class tab : tabs()) {
            Selection selected = restore(tab.getTypeId(), sites);
            if (selected == null || readSnapshot(tab.getTypeId(), selected) == null) return false;
        }
        return true;
    }

    public static void initialize(InitializationProgress progress) throws Exception {
        ResourceUpdates.ensureAvailable();
        long revision = VodSubscriptions.revision();
        List<Class> channels = tabs();
        for (int i = 0; i < channels.size(); i++) {
            checkRevision(revision);
            Class channel = channels.get(i);
            progress.channel(i, channels.size(), channel.getTypeName());
            Result result = page(channel.getTypeId(), "1", false);
            Selection selected = restore(channel.getTypeId(), SearchSources.initialSites());
            if (selected == null || result.getList().isEmpty()) throw new IOException("频道初始化失败：" + channel.getTypeName());
            if (readSnapshot(channel.getTypeId(), selected) == null) saveSnapshot(channel.getTypeId(), selected, result);
        }
        progress.channel(channels.size(), channels.size(), "");
        // Do not mark an interrupted or partial initialization as complete.
        checkRevision(revision);
        if (!Prefers.getPrefers().edit().putBoolean("mobile_home_initialized_v2:" + VodConfig.getCid(), true).commit())
            throw new IOException("Cannot save initialization state");
    }

    private static void checkRevision(long revision) throws InterruptedException {
        if (Thread.currentThread().isInterrupted() || revision != VodSubscriptions.revision()) {
            throw new InterruptedException("首页订阅已变更或加载已取消");
        }
    }

    private MobileHomeFeed() {}

    public static boolean isChannel(String id) { return id != null && id.startsWith(PREFIX); }

    public static List<Class> tabs() {
        List<Class> tabs = new ArrayList<>();
        String[] names = {"推荐", "动漫", "电影", "综艺"};
        String[] ids = {"recommend", "anime", "movie", "variety"};
        for (int i = 0; i < names.length; i++) {
            Class type = new Class();
            type.setTypeId(PREFIX + ids[i]);
            type.setTypeName(names[i]);
            tabs.add(type);
        }
        return tabs;
    }

    /** Use persisted source categories; no network or invented region mapping on tab entry. */
    public static List<Class> animeCategories() {
        List<Class> result = new ArrayList<>();
        Class all = new Class();
        all.setTypeId("");
        all.setTypeName("全部");
        result.add(all);
        Selection selected = restore(PREFIX + "anime", SearchSources.initialSites());
        if (selected == null) return result;
        for (Class category : selected.categories()) {
            Class item = new Class();
            item.setTypeId(category.getTypeId());
            item.setTypeName(category.getTypeName());
            result.add(item);
        }
        return result;
    }

    public static Result page(String channel, String page, boolean refresh) throws Exception {
        return page(channel, page, refresh, "");
    }

    public static Result page(String channel, String page, boolean refresh, String animeCategory) throws Exception {
        if (animeCategory == null || (!animeCategory.isEmpty() && !channel.equals(PREFIX + "anime")))
            throw new IllegalArgumentException("Invalid anime category");
        // Pull-to-refresh updates videos; source configuration has its own manual/periodic update.
        ResourceUpdates.ensureAvailable();
        long revision = VodSubscriptions.revision();
        List<Site> sites = SearchSources.initialSites();
        String kind = channel.substring(PREFIX.length());
        String pool = com.github.catvod.utils.Crypto.md5(App.gson().toJson(sites));
        String selectionKey = channel + ":" + VodConfig.getCid() + ":" + pool;
        Selection selected = selections.get(selectionKey);
        if (selected == null) selected = restore(channel, sites);
        if (selected != null && !refresh) {
            if ("1".equals(page)) {
                Result snapshot = animeCategory.isEmpty() ? readSnapshot(channel, selected) : null;
                if (snapshot != null) {
                    selections.put(selectionKey, selected);
                    return snapshot;
                }
            }
            PageCache.Entry local = PageCache.read(cacheKey(channel, page, selected, animeCategory));
            if (local != null && local.fresh()) {
                selections.put(selectionKey, selected);
                android.util.Log.i("MobileHomeFeed", "Disk cache hit " + kind + " / " + page);
                return local.result();
            }
        }
        if ("1".equals(page) && selected == null) {
            selected = select(sites, kind);
            checkRevision(revision);
            selections.keySet().removeIf(key -> key.startsWith(channel + ":"));
            selections.put(selectionKey, selected);
            save(channel, selected);
        }
        if (selected == null) throw new IOException("订阅已更新，请下拉刷新首页");
        Site site = selected.site();
        List<Callable<Result>> jobs = new ArrayList<>();
        List<Class> types = selected.categories().stream().filter(type -> matchesAnimeCategory(type, animeCategory)).toList();
        if (types.isEmpty()) throw new IOException("当前资源没有该动漫分类");
        for (Class type : types) jobs.add(() -> fetch(site, type.getTypeId(), page));
        String cacheKey = cacheKey(channel, page, selected, animeCategory);
        PageCache.Entry cached = PageCache.read(cacheKey);
        if (!refresh && cached != null && cached.fresh()) return cached.result();
        var futures = requests.invokeAll(jobs, 12, TimeUnit.SECONDS);
        checkRevision(revision);
        LinkedHashMap<String, Vod> videos = new LinkedHashMap<>();
        int pageCount = 1;
        boolean unknownPageCount = false;
        int succeeded = 0;
        for (var future : futures) {
            try {
                Result result = future.get();
                succeeded++;
                unknownPageCount |= result.getPageCount() == 0;
                pageCount = Math.max(pageCount, result.getPageCount());
                for (Vod vod : result.getList()) {
                    if (!EXCLUDED.matcher(vod.getTypeName()).find()) videos.putIfAbsent(vod.getSiteKey() + ":" + vod.getId(), vod);
                }
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException e) {
                android.util.Log.w("MobileHomeFeed", "Channel category failed", e);
            }
        }
        if (succeeded == 0 || ("1".equals(page) && videos.isEmpty())) {
            if (cached != null) {
                Result fallback = cached.result();
                fallback.setMsg("加载失败，正在显示上次缓存内容");
                return fallback;
            }
            if ("1".equals(page)) selections.remove(selectionKey);
            throw new IOException("首页来源加载失败，请下拉重试");
        }
        JsonObject data = new JsonObject();
        data.add("list", App.gson().toJsonTree(new ArrayList<>(videos.values())));
        data.addProperty("pagecount", unknownPageCount ? 0 : pageCount);
        Result result = App.gson().fromJson(data, Result.class);
        if (succeeded < jobs.size()) result.setMsg("部分分类加载失败，可下拉重试");
        PageCache.write(cacheKey, result);
        if ("1".equals(page) && animeCategory.isEmpty()) saveSnapshot(channel, selected, result);
        return result;
    }

    private static boolean matchesAnimeCategory(Class type, String category) {
        return category.isEmpty() || type.getTypeId().equals(category);
    }

    private static synchronized Selection select(List<Site> sites, String kind) throws Exception {
        List<Callable<Selection>> probes = new ArrayList<>();
        for (Site site : sites) {
            // CMS has a bounded, inspectable listing contract; do not initialize all third-party plugins on startup.
            if (site.getType() != 0 && site.getType() != 1) continue;
            probes.add(() -> {
                try { return assess(site, kind); }
                catch (Exception e) {
                    android.util.Log.w("MobileHomeFeed", kind + " / " + site.getName() + ": " + e.getMessage());
                    throw e;
                }
            });
        }
        var futures = requests.invokeAll(probes, 18, TimeUnit.SECONDS);
        Selection best = null;
        for (var future : futures) {
            try {
                Selection candidate = future.get();
                if (best == null || candidate.latency() < best.latency()) best = candidate;
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException e) {
                android.util.Log.w("MobileHomeFeed", "Candidate did not pass channel checks", e);
            }
        }
        if (best == null) throw new IOException("当前已启用来源未通过分类、列表及播放地址检查，请下拉重试");
        android.util.Log.i("MobileHomeFeed", "Selected " + kind + ": " + best.site().getName());
        return best;
    }

    private static Selection assess(Site site, String kind) throws Exception {
        long start = android.os.SystemClock.elapsedRealtime();
        String metadataKey = "mobile-home-types-v2:" + ResourceUpdates.lastUpdated() + ":" + SearchSources.identity(site);
        PageCache.Entry cached = PageCache.read(metadataKey);
        Result metadata;
        if (cached != null && cached.fresh()) metadata = cached.result();
        else {
            metadata = request(site, okhttp3.HttpUrl.get(site.getApi()).newBuilder()
                    .removeAllQueryParameters("ac").removeAllQueryParameters("t")
                    .removeAllQueryParameters("pg").build());
            if (metadata.getTypes().isEmpty()) throw new IOException("Source returned no categories");
            PageCache.write(metadataKey, metadata);
        }
        List<Class> categories = metadata.getTypes().stream().filter(type -> kind.equals("recommend")
                ? matches("movie", type.getTypeName()) || matches("anime", type.getTypeName()) || matches("variety", type.getTypeName())
                : matches(kind, type.getTypeName())).toList();
        List<Class> leaves = categories.stream().filter(type -> !List.of("电影", "电影片", "动漫", "动漫片", "综艺", "综艺片").contains(type.getTypeName())).toList();
        if (!leaves.isEmpty()) categories = leaves;
        if (categories.isEmpty()) throw new IOException("No matching category");
        if (kind.equals("recommend")) {
            List<Class> mixed = new ArrayList<>();
            for (String group : List.of("movie", "anime", "variety")) {
                categories.stream().filter(type -> matches(group, type.getTypeName())).findFirst().ifPresent(mixed::add);
            }
            categories = mixed;
        }
        Result sample = fetch(site, categories.get(0).getTypeId(), "1");
        Vod video = sample.getList().stream().filter(vod -> !EXCLUDED.matcher(vod.getTypeName()).find()
                && !vod.getPic().isEmpty() && !vod.getId().isEmpty()).findFirst()
                .orElseThrow(() -> new IOException("No usable video metadata"));
        // Some CMS return abbreviated category records: verify the actual detail contract as well.
        Result detail = fetchDetail(site, video.getId());
        if (detail.getList().isEmpty() || !detail.getVod().getId().equals(video.getId())) throw new IOException("Empty detail");
        verifyMedia(site, detail.getVod().getPlayUrl());
        return new Selection(site, metadata, categories, System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime() - start);
    }

    private static Result fetchDetail(Site site, String id) throws Exception {
        return request(site, okhttp3.HttpUrl.get(site.getApi()).newBuilder().setQueryParameter("ac", site.getType() == 0 ? "videolist" : "detail").setQueryParameter("ids", id).build());
    }

    private static void verifyMedia(Site site, String lines) throws Exception {
        Exception failure = new IOException("No direct media URL");
        int tried = 0;
        for (String line : lines.split("\\$\\$\\$")) {
            String episode = line.split("#")[0];
            String url = episode.substring(episode.indexOf('$') + 1);
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue;
            if (tried++ == 2) break;
            try {
                verifyUrl(site, url);
                return;
            } catch (IOException e) { failure = e; }
        }
        throw failure;
    }

    private static void verifyUrl(Site site, String url) throws IOException {
        okhttp3.Request.Builder request = new okhttp3.Request.Builder().url(url).header("Range", "bytes=0-65535");
        site.getHeader().forEach(request::header);
        okhttp3.Call call = SearchSources.context(site.getKey()).httpClient().newCall(request.build());
        call.timeout().timeout(3, TimeUnit.SECONDS);
        try (okhttp3.Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Media HTTP " + response.code());
            byte[] bytes = response.body().byteStream().readNBytes(65536);
            String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            boolean manifest = text.trim().startsWith("#EXTM3U") && (text.contains("#EXTINF") || text.contains("#EXT-X-STREAM-INF"));
            boolean media = bytes.length > 376 && bytes[0] == 0x47 && bytes[188] == 0x47;
            boolean mp4 = bytes.length > 12 && new String(bytes, 4, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("ftyp");
            if (!manifest && !media && !mp4) throw new IOException("Unrecognized media response");
        }
    }

    private static boolean matches(String kind, String name) {
        if (EXCLUDED.matcher(name).find()) return false;
        return switch (kind) {
            case "anime" -> name.matches(".*(动漫|动画|動畫).*");
            case "movie" -> name.matches(".*(电影|電影|动作片|喜剧片|爱情片|科幻片|恐怖片|剧情片|战争片|记录片|紀錄片).*") && !name.contains("动画");
            case "variety" -> name.contains("综艺") || name.contains("綜藝");
            default -> false;
        };
    }

    private static Result fetch(Site site, String category, String page) throws Exception {
        okhttp3.HttpUrl url = okhttp3.HttpUrl.get(site.getApi()).newBuilder()
                .setQueryParameter("ac", site.getType() == 0 ? "videolist" : "detail").setQueryParameter("t", category).setQueryParameter("pg", page).build();
        return request(site, url);
    }

    private static Result request(Site site, okhttp3.HttpUrl url) throws Exception {
        okhttp3.Request.Builder request = new okhttp3.Request.Builder().url(url);
        site.getHeader().forEach(request::header);
        okhttp3.Call call = SearchSources.context(site.getKey()).httpClient().newCall(request.build());
        call.timeout().timeout(4, TimeUnit.SECONDS);
        try (okhttp3.Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("HTTP " + response.code());
            String body = response.body().string();
            if (site.getType() == 0) {
                if (!body.contains("<rss") || !body.contains("<list")) throw new IOException("Invalid CMS XML response");
            } else {
                com.google.gson.JsonElement parsed = com.google.gson.JsonParser.parseString(body);
                if (!parsed.isJsonObject() || !parsed.getAsJsonObject().has("list")
                        || !parsed.getAsJsonObject().get("list").isJsonArray()) throw new IOException("Invalid CMS JSON response");
            }
            Result result = Result.fromType(site.getType(), body);
            for (Vod vod : result.getList()) vod.setSite(site);
            return result;
        }
    }
}
