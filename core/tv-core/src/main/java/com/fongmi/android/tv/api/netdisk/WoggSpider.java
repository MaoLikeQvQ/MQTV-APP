package com.fongmi.android.tv.api.netdisk;

import com.fongmi.tv.core.TvCore;

import android.net.Uri;
import com.github.catvod.crawler.Spider;
import com.fongmi.android.tv.bean.Result;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** 内置 WoGG 站点适配，不加载第三方 JAR；分享选集由原生夸克与 UC 模块解析。 */
public final class WoggSpider extends Spider {
    // Mobile subscribes to incremental results. Leanback reads one snapshot for selection.
    private static final boolean TV = "leanback".equals(TvCore.options().flavor());
    private static final Map<String, WoggSpider> INSTANCES = new ConcurrentHashMap<>();
    private static final Pattern SHARE = Pattern.compile("https://(?:pan\\.quark\\.cn|drive\\.uc\\.cn)/s/[A-Za-z0-9]+(?:\\?pwd=[A-Za-z0-9]+)?");
    public interface DetailListener {
        void onDetail(String siteKey, String vodId, Result result, boolean complete, String error);
    }
    private static final java.util.concurrent.CopyOnWriteArrayList<DetailListener> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.concurrent.ExecutorService SCANS = new java.util.concurrent.ThreadPoolExecutor(3, 3, 0,
            java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<>(32));
    private final Map<String, Scan> scans = new ConcurrentHashMap<>();
    private static final class Scan {
        final java.util.concurrent.CompletableFuture<String> first = new java.util.concurrent.CompletableFuture<>();
        volatile String latest;
    }
    public static AutoCloseable observe(DetailListener listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }
    public static boolean isScanning(String key, String id) {
        WoggSpider spider = INSTANCES.get(key);
        return spider != null && spider.scans.containsKey(id);
    }
    public static void refresh(String key, String id) {
        var site = com.fongmi.android.tv.api.config.VodConfig.get().getSite(key);
        if (supports(site.getApi())) {
            var spider = site.spider();
            if (spider instanceof WoggSpider wogg) wogg.startScan(id);
        }
    }
    private final String config;
    private final List<String> sites;

    private WoggSpider(String key, String config) {
        this.siteKey = key;
        this.config = config;
        this.sites = sites(config);
    }

    public static boolean supports(String api) {
        return "csp_Wogg".equals(api) || "csp_WoGGGuard".equals(api) || "csp_WoggGuard".equals(api);
    }

    public static WoggSpider get(String key, String ext) {
        return INSTANCES.compute(key, (k, previous) -> previous != null && previous.config.equals(ext) ? previous : new WoggSpider(key, ext));
    }

    static List<String> sites(String ext) {
        List<String> result = new ArrayList<>();
        try {
            JSONObject object = new JSONObject(ext);
            Object value = object.has("siteUrl") ? object.opt("siteUrl") : object.opt("site");
            JSONArray values = value instanceof JSONArray ? (JSONArray) value : new JSONArray().put(value);
            for (int i = 0; i < values.length(); i++) {
                String site = values.optString(i);
                if (QuarkDrive.https(site)) result.add(site);
            }
        } catch (Exception ignored) { /* Guard feeds may not expose their site configuration. */ }
        if (result.isEmpty()) result.add("https://www.wogg.net/");
        return List.copyOf(result);
    }

    static JSONArray search(Document doc) throws Exception {
        JSONArray result = new JSONArray();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        String host = Uri.parse(doc.baseUri()).getHost();
        for (Element a : doc.select("a[href*=/voddetail/]")) {
            String url = a.absUrl("href");
            if (!QuarkDrive.https(url) || !java.util.Objects.equals(host, Uri.parse(url).getHost())) continue;
            String title = a.hasAttr("title") ? a.attr("title").trim() : a.text().trim();
            if (title.isEmpty() || !seen.add(url)) continue;
            Element card = a.closest(".module-search-item");
            Element image = card == null ? null : card.selectFirst("img");
            String poster = "";
            if (image != null) for (String attr : List.of("data-src", "data-original", "src")) {
                if (!image.attr(attr).isEmpty()) { poster = image.absUrl(attr); break; }
            }
            result.put(new JSONObject().put("vod_id", url).put("vod_name", title).put("vod_pic", poster)
                    .put("vod_remarks", card == null ? "" : card.select(".video-serial").text()));
        }
        return result;
    }

    @Override public String homeContent(boolean filter) throws Exception {
        Exception failure = null;
        for (String site : sites) {
            try { return new JSONObject().put("list", search(Jsoup.parse(QuarkDrive.text(site), site))).toString(); }
            catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedException();failure = e; }
        }
        throw new IOException("所有玩偶镜像均请求失败", failure);
    }

    @Override public String searchContent(String keyword, boolean quick) throws Exception { return searchContent(keyword, quick, "1"); }

    @Override public String searchContent(String keyword, boolean quick, String page) throws Exception {
        if (keyword.trim().isEmpty()) throw new IOException("请输入片名");
        Exception failure = null;
        for (String site : sites) {
            try {
                String path = "/index.php/vodsearch/" + Uri.encode(keyword.trim()) + "----------" + Integer.parseInt(page) + "---.html";
                String url = java.net.URI.create(site).resolve(path).toString();
                return new JSONObject().put("list", search(Jsoup.parse(QuarkDrive.text(url), url))).toString();
            } catch (Exception e) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                failure = e;
            }
        }
        throw new IOException("所有玩偶镜像均请求失败", failure);
    }

    @Override public String detailContent(List<String> ids) throws Exception {
        Scan scan = startScan(ids.get(0));
        if (!TV && scan.latest != null) return scan.latest;
        try { return scan.first.get(TV ? 25 : 90, java.util.concurrent.TimeUnit.SECONDS); }
        catch (java.util.concurrent.TimeoutException timeout) {
            // Leave time for the native player's 30-second detail deadline.
            if (scan.latest != null) return scan.latest;
            throw new IOException("网盘目录加载超时，请重试", timeout);
        }
        catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception failure) throw failure;
            throw new IOException("夸克详情扫描失败");
        }
    }

    private Scan startScan(String id) {
        Scan next = new Scan();
        Scan existing = scans.putIfAbsent(id, next);
        if (existing != null) return existing;
        try { SCANS.execute(() -> scan(id, next)); }
        catch (java.util.concurrent.RejectedExecutionException e) {
            scans.remove(id, next);
            next.first.completeExceptionally(new IOException("扫描队列已满，请稍后重试"));
        }
        return next;
    }

    private void publish(String id, Scan scan, String body, boolean complete, String error) {
        if (INSTANCES.get(siteKey) != this) return;
        if (body != null) {
            scan.latest = body;
            if (!TV || complete) scan.first.complete(body);
        }
        for (DetailListener listener : LISTENERS) {
            try {
                // Playback mutates selection flags; each observer owns its snapshot.
                Result result = body == null ? Result.empty() : Result.fromJson(body);
                if (!result.getList().isEmpty()) result.getVod().setFlags();
                listener.onDetail(siteKey, id, result, complete, error);
            }
            catch (RuntimeException ignored) { android.util.Log.w("WoggSpider", "Detail observer failed"); }
        }
    }

    private String body(String id, String title, String synopsis, Map<String, List<String>> lines) throws Exception {
        List<String> flags = new ArrayList<>(), lists = new ArrayList<>();
        for (var line : lines.entrySet()) if (!line.getValue().isEmpty()
                && com.fongmi.android.tv.api.config.NetdiskAccess.lineAllowed(line.getKey())) {
            flags.add(line.getKey()); lists.add(String.join("#", line.getValue()));
        }
        JSONObject video = new JSONObject().put("vod_id", id).put("vod_name", title).put("vod_content", synopsis)
                .put("vod_play_from", String.join("$$$", flags)).put("vod_play_url", String.join("$$$", lists));
        return new JSONObject().put("list", new JSONArray().put(video)).toString();
    }

    private static String cachedAccount(boolean uc) {
        try {
            if (uc) {
                var auth = com.fongmi.android.tv.api.config.UcAuthorization.get();
                return auth.authorized() ? auth.session().accountId() : "";
            }
            var auth = com.fongmi.android.tv.api.config.QuarkAuthorization.get();
            return auth.authorized() ? auth.session().accountId() : "";
        } catch (IOException ignored) {
            // An unavailable provider must not block the other one; its share scan reports the error.
            return "";
        }
    }

    private void scan(String originalId, Scan scan) {
        boolean privateScan = com.fongmi.android.tv.setting.Setting.isIncognito();
        String failure = "";
        try {
            String quarkAccount = cachedAccount(false), ucAccount = cachedAccount(true);
            boolean quarkCached = !quarkAccount.isEmpty(), ucCached = !ucAccount.isEmpty();
            // Include both account identities so cached lines never survive an account switch.
            String account = quarkAccount;
            if (ucCached) account += "\u0000uc:" + ucAccount;
            String cacheKey = "detail:" + com.github.catvod.utils.Crypto.md5(account + "\u0000" + siteKey + "\u0000" + config + "\u0000" + originalId);
            JSONObject cached = quarkCached ? QuarkPlaybackCache.get(cacheKey) : ucCached ? UcPlaybackCache.get(cacheKey) : null;
            if (cached != null && !cached.optString("body").isEmpty()) {
                String body = cached.getString("body");
                publish(originalId, scan, body, false, "");
                // Only complete scans are persisted. Playback can reuse them on both devices.
                if (INSTANCES.get(siteKey) == this) scan.first.complete(body);
            }
            String url = originalId;
            if (url.matches("[0-9]+")) url = java.net.URI.create(sites.get(0)).resolve("/index.php/voddetail/" + url + ".html").toString();
            if (!QuarkDrive.https(url) || !Uri.parse(url).getPath().contains("/voddetail/")) throw new IOException("玩偶详情地址无效，请重新搜索");
            Document doc = Jsoup.parse(QuarkDrive.text(url), url);
            var matcher = SHARE.matcher(doc.outerHtml());
            LinkedHashSet<String> shares = new LinkedHashSet<>();
            JSONArray previousShares = cached == null ? null : cached.optJSONArray("shares");
            if (previousShares != null) for (int i = 0; i < previousShares.length(); i++) shares.add(previousShares.optString(i));
            while (matcher.find()) shares.add(matcher.group());
            if (shares.isEmpty()) throw new IOException("该玩偶详情没有可用的夸克或 UC 分享");
            Element title = doc.selectFirst("h1");
            Element synopsis = doc.selectFirst(".vod_content,.module-info-introduction-content,.module-info-introduction,.video-info-content,.stui-content__desc");
            String name = title == null ? doc.title() : title.text();
            String content = synopsis == null ? "" : synopsis.text();
            Map<String, List<String>> lines = new java.util.LinkedHashMap<>();
            if (scan.latest != null) {
                var vod = Result.fromJson(scan.latest).getVod().setFlags();
                for (var flag : vod.getFlags()) {
                    List<String> episodes = new ArrayList<>();
                    for (var episode : flag.getEpisodes()) episodes.add(episode.getName() + "$" + episode.getUrl());
                    lines.put(flag.getFlag(), episodes);
                }
            }
            int index = 0;
            boolean complete = true;
            for (String share : shares) {
                if (Thread.currentThread().isInterrupted() || INSTANCES.get(siteKey) != this) throw new java.io.InterruptedIOException();
                boolean uc = "drive.uc.cn".equals(Uri.parse(share).getHost());
                if (!com.fongmi.android.tv.api.config.NetdiskAccess.authorized(uc)) continue;
                final String flag = (uc ? "UC" : "夸克") + " · 分享" + (++index);
                try {
                    List<String> saved = uc ? UcDrive.get().cachedEpisodes(share) : QuarkDrive.get().cachedEpisodes(share);
                    if (!saved.isEmpty()) { lines.put(flag, saved); publish(originalId, scan, body(originalId, name, content, lines), false, ""); }
                    java.util.function.Consumer<List<String>> progress = episodes -> {
                        lines.put(flag, episodes);
                        try { publish(originalId, scan, body(originalId, name, content, lines), false, ""); }
                        catch (Exception e) { throw new IllegalStateException("无法更新选集", e); }
                    };
                    List<String> merged = uc ? UcDrive.get().episodes(share, progress) : QuarkDrive.get().episodes(share, progress);
                    lines.put(flag, merged);
                    publish(originalId, scan, body(originalId, name, content, lines), false, "");
                } catch (IOException e) { complete = false; failure = publicError(e); }
            }
            if (lines.isEmpty()) throw new IOException(failure.isEmpty() ? "网盘分享没有可播放选集" : failure);
            String result = body(originalId, name, content, lines);
            // Never replace a complete disk snapshot with a failed or canceled scan.
            if (complete && !privateScan) {
                JSONObject snapshot = new JSONObject().put("body", result).put("shares", new JSONArray(shares));
                if (quarkCached) QuarkPlaybackCache.put(cacheKey, snapshot);
                else if (ucCached) UcPlaybackCache.put(cacheKey, snapshot);
            }
            scan.latest = result;
        } catch (Exception e) {
            failure = e instanceof IOException io ? publicError(io) : "网盘详情扫描失败，请重试";
            if (scan.latest == null) scan.first.completeExceptionally(new IOException(failure));
        } finally {
            scans.remove(originalId, scan);
            publish(originalId, scan, scan.latest, true, failure);
        }
    }

    @Override public String playerContent(String flag, String id, List<String> vipFlags) throws Exception {
        try { return new JSONObject().put("parse", 0).put("url", id.startsWith("uc-native:") ? UcDrive.get().play(id) : QuarkDrive.get().play(id)).toString(); }
        catch (IOException e) { throw new IllegalArgumentException(publicError(e)); }
    }

    private static String publicError(IOException error) {
        String message = error.getMessage();
        if (message == null || message.contains("://") || message.contains("\n")) return "网盘网络请求失败；当前授权保留，请重试";
        return message;
    }
}
