package com.fongmi.android.tv.api.config;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.feed.FeedHttp;
import com.fongmi.android.tv.api.config.feed.PluginConsent;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.api.netdisk.WoggSpider;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Rule;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.player.media.MediaCacheKey;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.tv.core.feed.PluginManifest;
import com.fongmi.tv.core.feed.ResourceFeed;
import com.github.catvod.bean.Doh;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Json;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import okhttp3.OkHttpClient;

public class VodConfig extends BaseConfig {

    private static final String TAG = VodConfig.class.getSimpleName();

    // Publish the list, its owners and the selected subscription together after all validation.
    private volatile State state = new State();

    private static final class State {
        Config config;
        PluginConsent consent;
        VodConfig context;
        String repository = "";
        String networkDigest = "";
        boolean multiple;
        Site home = new Site();
        String wall = "";
        Parse parse = new Parse();
        List<Doh> doh = List.of();
        List<Rule> rules = List.of();
        List<String> ads = List.of();
        List<String> flags = List.of();
        List<Parse> parses = List.of();
        List<Header> headers = List.of();
        List<Proxy> proxies = List.of();
        List<String> hosts = List.of();
        final List<Site> sites = new ArrayList<>();
        final Map<String, Site> byKey = new HashMap<>();
        final Map<String, Site> legacySites = new HashMap<>();
        final Map<String, String> legacyKeys = new HashMap<>();
        final Map<String, VodConfig> owners = new HashMap<>();
        private OkHttpClient client;

        synchronized OkHttpClient client() {
            if (client == null) client = OkHttp.repository(headers, proxies, hosts);
            return client;
        }
    }

    public static VodConfig get() {
        return Loader.INSTANCE;
    }

    public static int getCid() {
        return get().getConfig().getId();
    }

    public static String getUrl() {
        return get().getConfig().getUrl();
    }

    public static String getDesc() {
        return get().getConfig().getDesc();
    }

    public static int getHomeIndex() {
        return get().getSites().indexOf(get().getHome());
    }

    public static boolean hasParse() {
        return !get().getParses().isEmpty();
    }

    public static void load(Config config, Callback callback) {
        get().config(config).load(callback);
    }

    public VodConfig init() {
        return config(Config.vod());
    }

    public VodConfig config(Config config) {
        this.config = config;
        return this;
    }

    @Override
    public Config getConfig() {
        Config active = state.config;
        return active == null ? super.getConfig() : active;
    }

    public synchronized VodConfig clear() {
        state = new State();
        config = null;
        BaseLoader.get().clear();
        RuleConfig.get().invalidate();
        return this;
    }

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected Config defaultConfig() {
        return Config.vod();
    }

    @Override
    protected void postEvent() {
        super.postEvent();
        ConfigEvent.vod();
    }

    @Override
    protected void load(Config config) throws Exception {
        if (config.isEmpty()) {
            if (this.config == config) clear().config(config);
            return;
        }
        JsonObject snapshot = cached(config);
        boolean fetch = snapshot == null || !snapshot.has("sites") || snapshot.has("urls");
        if (fetch) snapshot = refreshSnapshot(config, TAG);
        synchronized (this) {
            if (Thread.currentThread().isInterrupted() || this.config != config) throw new InterruptedException();
            if (fetch) config.storeSnapshot(snapshot.toString());
            applySnapshot(config, snapshot);
            if (fetch) config.save();
        }
    }

    private static JsonObject cached(Config config) {
        try {
            String json = config.snapshot();
            if (TextUtils.isEmpty(json)) return null;
            return JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** No database writes, plugin execution, live imports or changes to the running subscription. */
    public static JsonObject refreshSnapshot(Config config, String tag) throws Exception {
        return refreshSnapshot(config, new FeedHttp(tag));
    }

    static JsonObject refreshSnapshot(Config config, FeedHttp feed) throws Exception {
        if (config.isEmpty()) throw new IllegalArgumentException("请先添加订阅");
        JsonObject snapshot = ResourceFeed.refresh(config.getUrl(), UrlUtil.convert(config.getUrl()), cached(config), feed);
        searchContext(config, snapshot, null);
        return snapshot;
    }

    @Override
    protected boolean isLoaded() {
        // Explicit count:0 is a valid loaded snapshot, not a reason to poll the server.
        return state.config != null;
    }

    /** Reconstruct a committed snapshot without network calls, even for legacy cached rules. */
    public synchronized void applySnapshot(Config config, JsonObject snapshot) {
        PluginConsent consent = PluginConsent.read(config, snapshot);
        State next = searchContext(config, snapshot, consent).state;
        Map<String, Site> preferences = Site.findAll().stream().collect(Collectors.toMap(Site::getKey, Function.identity()));
        for (Site site : next.sites) site.sync(preferences.get(site.getKey()));
        next.home = next.sites.stream().filter(site -> site.getKey().equals(config.getHome())).findFirst()
                .orElse(next.sites.isEmpty() ? new Site() : next.sites.get(0));
        next.home.setSelected(true);
        config.setHome(next.home.getKey());
        config.setLogo(Json.safeString(snapshot, "logo"));
        config.setAssrt(Json.safeString(snapshot, "assrt"));
        config.setNotice(Json.safeString(snapshot, "notice"));
        config.setDanmaku(Json.safeString(snapshot, "danmaku"));
        if (state.config != null && (state.config.getId() != config.getId()
                || !Objects.equals(state.consent, consent)
                || !TextUtils.equals(state.config.snapshot(), config.snapshot()))) BaseLoader.get().clear();
        this.config = config;
        state = next;
        RuleConfig.get().invalidate();
    }

    private static VodConfig searchContext(Config config, JsonObject snapshot, PluginConsent consent) {
        if (snapshot.has("urls") || !snapshot.has("sites") || !snapshot.get("sites").isJsonArray()) {
            throw new IllegalArgumentException("订阅缺少完整站点列表");
        }
        if (snapshot.getAsJsonArray("sites").isEmpty() && !"0".equals(Json.safeString(snapshot, "count"))) {
            throw new IllegalArgumentException("空订阅需要明确的站点数量");
        }
        boolean allowed = consent != null && consent.allowed();
        VodConfig root = repository(config, snapshot, consent);
        Map<String, VodConfig> children = new HashMap<>();
        for (JsonElement element : snapshot.getAsJsonArray("sites")) {
            JsonObject value = element.getAsJsonObject();
            if (!allowed && PluginManifest.externalSite(value, WoggSpider::supports)) continue;
            String owner = ResourceFeed.owner(value);
            VodConfig context = owner.isEmpty() ? root : children.computeIfAbsent(owner,
                    id -> repository(config, ResourceFeed.globals(snapshot, id), consent));
            Site site = Site.objectFrom(allowed ? value : PluginManifest.passive(value),
                    allowed && owner.isEmpty() ? Json.safeString(snapshot, "spider") : "");
            if (site.isEmpty() || site.getKey().isEmpty() || site.getApi().isEmpty()) {
                throw new IllegalArgumentException("站点配置无效，请检查 key、api 和字段类型");
            }
            if (root.state.byKey.putIfAbsent(site.getKey(), site) != null) continue;
            root.state.sites.add(site);
            String address = owner.isEmpty() ? config.getUrl() : ResourceFeed.sourceAddress(snapshot, owner);
            String original = owner.isEmpty() ? site.getKey() : Json.safeString(value, "originalKey");
            String legacy = SearchSources.legacyKey(address, original);
            root.state.legacySites.put(legacy, site);
            root.state.legacyKeys.put(site.getKey(), legacy);
            if (context != root) {
                context.state.byKey.put(site.getKey(), site);
                context.state.sites.add(site);
                root.state.owners.put(site.getKey(), context);
            }
        }
        if (!children.isEmpty()) {
            root.state.multiple = true;
            children.forEach((id, owner) -> {
                owner.state.multiple = true;
                owner.state.repository = id;
            });
        }
        return root;
    }

    private static VodConfig repository(Config config, JsonObject data, PluginConsent consent) {
        VodConfig context = new VodConfig().config(config);
        State state = context.state;
        state.config = config;
        state.consent = consent;
        state.context = context;
        JsonObject network = new JsonObject();
        for (String field : List.of("headers", "proxy", "hosts", "doh"))
            if (data.has(field)) network.add(field, data.get(field));
        state.networkDigest = ResourceFeed.digest(network.toString());
        boolean allowed = consent != null && consent.allowed();
        state.wall = Json.safeString(data, "wallpaper");
        state.headers = Header.arrayFrom(inline(data, "headers"));
        state.proxies = Proxy.arrayFrom(inline(data, "proxy"));
        JsonArray rules = new JsonArray();
        for (JsonElement rule : inline(data, "rules"))
            rules.add(allowed ? rule : PluginManifest.passive(rule.getAsJsonObject()));
        state.rules = Rule.arrayFrom(rules);
        state.doh = Doh.arrayFrom(inline(data, "doh"));
        state.flags = Json.safeListString(data, "flags");
        state.hosts = Json.safeListString(data, "hosts");
        state.ads = Json.safeListString(data, "ads");
        state.parses = Json.safeListElement(data, "parses").stream()
                .filter(value -> allowed || !PluginManifest.externalParser(value.getAsJsonObject()))
                .map(Parse::objectFrom)
                .distinct().collect(Collectors.toCollection(ArrayList::new));
        if (!state.parses.isEmpty()) {
            state.parses.add(0, Parse.god());
            state.parse = state.parses.stream().filter(item -> item.getName().equals(config.getParse()))
                    .findFirst().orElse(state.parses.get(0));
            state.parse.setSelected(true);
        }
        return context;
    }

    private static JsonArray inline(JsonObject data, String key) {
        JsonArray result = new JsonArray();
        if (data.has(key) && data.get(key).isJsonArray()) {
            for (JsonElement item : data.getAsJsonArray(key)) if (item.isJsonObject()) result.add(item);
        }
        return result;
    }

    public PluginConsent pluginConsent() {
        return state.consent;
    }

    /** A stale async site or parser must not create a new loader after revocation or a switch. */
    public boolean acceptsPlugin(Site site) {
        State active = state;
        return site != null && active.byKey.get(site.getKey()) == site
                && active.consent != null && active.consent.allowed();
    }

    /** Old queued requests cannot borrow credentials from a newly selected site with the same key. */
    public static VodConfig ownerOf(Site site) {
        State active = get().state;
        if (active.byKey.get(site.getKey()) != site) throw new IllegalStateException("站点已更新，请重试");
        return active.owners.getOrDefault(site.getKey(), active.context);
    }

    public VodConfig contextFor(String key) {
        State current = state;
        // Even a root site captures the old context while an in-flight request finishes.
        return current.owners.getOrDefault(key, current.context == null ? this : current.context);
    }

    private static boolean requiresRepositoryNetwork(State context) {
        return !context.proxies.isEmpty() || !context.hosts.isEmpty() || !context.headers.isEmpty();
    }

    public boolean supportsWebParsing() {
        State current = state;
        // Android WebView has a shared cookie store and no per-view proxy / host policy.
        return !current.multiple && !requiresRepositoryNetwork(current);
    }

    public void bindPlayback(Result result, Site site) {
        State current = state;
        if (current.config == null || current.byKey.get(site.getKey()) != site)
            throw new IllegalStateException("站点已更新，请重新播放");
        result.setPlaybackClient(current.client());
        result.setRepositoryNetwork(requiresRepositoryNetwork(current));
        result.setCacheScope(MediaCacheKey.scope(current.config.getId(), current.config.getUrl(),
                current.repository, SearchSources.identity(site), current.networkDigest));
    }

    public OkHttpClient httpClient() {
        return state.client();
    }

    public List<Site> getSites() {
        return state.sites;
    }

    public List<Parse> getParses() {
        return state.parses;
    }

    public List<Doh> getDoh() {
        List<Doh> items = Doh.get(App.get());
        List<Doh> doh = state.doh;
        items.removeAll(doh);
        items.addAll(doh);
        return items;
    }

    public List<Rule> getRules() {
        return state.rules;
    }

    public List<Parse> getParses(int type) {
        return getParses().stream().filter(item -> item.getType() == type).toList();
    }

    public List<Parse> getParses(int type, String flag) {
        List<Parse> items = getParses(type);
        List<Parse> filter = items.stream().filter(item -> item.getExt().getFlag().contains(flag)).toList();
        return filter.isEmpty() ? items : filter;
    }

    public List<String> getFlags() {
        return state.flags;
    }

    public List<String> getAds() {
        return state.ads;
    }

    public Parse getParse() {
        return state.parse;
    }

    public void setParse(Parse parse) {
        State current = state;
        current.parse = parse;
        current.parses.forEach(item -> item.setSelected(parse));
        Config config = getConfig();
        config.setParse(parse.getName());
        config.save();
    }

    public Site getHome() {
        return state.home;
    }

    public void setHome(Site site) {
        State current = state;
        current.home = site;
        current.sites.forEach(item -> item.setSelected(site));
        Config config = getConfig();
        config.setHome(site.getKey());
        config.save();
        RefreshEvent.home();
    }

    public String getWall() {
        return state.wall;
    }

    public Parse getParse(String name) {
        return getParses().stream().filter(item -> item.getName().equals(name)).findFirst().orElse(new Parse());
    }

    public Site getSite(String key) {
        State active = state;
        Site site = active.byKey.get(key);
        if (site == null) site = active.legacySites.get(key);
        return site == null ? new Site() : site;
    }

    /** Read existing history, favorites and tracks in place. Never rename or merge another site's data. */
    public String legacyRecordKey(int cid, String key) {
        State active = state;
        if (active.config == null || cid != active.config.getId() || key == null
                || !key.endsWith(AppDatabase.SYMBOL + cid)) return null;
        int end = key.indexOf(AppDatabase.SYMBOL);
        if (end <= 0) return null;
        String alias = active.legacyKeys.get(key.substring(0, end));
        if (alias == null || active.byKey.containsKey(alias)) return null;
        return alias + key.substring(end);
    }

    private static class Loader {
        static final VodConfig INSTANCE = new VodConfig();
    }
}
