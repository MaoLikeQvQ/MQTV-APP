package com.fongmi.android.tv.api.config;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.api.Decoder;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Depot;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.utils.Crypto;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Search identities are separate from the selected home subscription and survive process restart. */
public final class SearchSources {
    private static final Map<String, VodConfig> contexts = new ConcurrentHashMap<>();
    private static final Map<String, List<Site>> subscriptions = new ConcurrentHashMap<>();
    private static final Map<String, String> resourceIds = new ConcurrentHashMap<>();
    private static boolean loaded;

    private SearchSources() {}

    /** Discard runtime identities after a database restore; persisted configuration is read again. */
    public static synchronized void invalidateRuntime() {
        contexts.clear();subscriptions.clear();resourceIds.clear();loaded=false;
    }

    public static synchronized void ensureLoaded() {
        if (loaded || !"mobile".equals(BuildConfig.FLAVOR)) return;
        Config config = Config.find(ResourceUpdates.URL, "聚合搜索资源", 0);
        if (config.getJson() != null && !config.getJson().isEmpty()) {
            try {
                register(config.getUrl(), config.getJson(), false);
            } catch (Exception e) {
                android.util.Log.w("SearchSources", "Invalid cached resource pool", e);
            }
        }
        loaded = true;
    }

    public static List<Site> initialSites() {
        ensureLoaded();
        List<Site> result = new ArrayList<>(subscriptions.getOrDefault(ResourceUpdates.URL, List.of()));
        // CMS nodes return quickly, without waiting behind hundreds of plugin initializations.
        result.sort(java.util.Comparator.comparingInt(site -> site.getType() == 0 || site.getType() == 1 ? 0 : 1));
        return result;
    }

    public record Discovery(List<Site> sites, List<Config> children) {}

    public static Discovery cachedOrRefresh(Config config, String tag) throws Exception {
        if (config.getJson() != null && !config.getJson().isEmpty()) {
            return new Discovery(register(config.getUrl(), config.getJson(), false), List.of());
        }
        return refresh(config, tag);
    }

    public static Discovery refresh(Config config, String tag) throws Exception {
        String json = Decoder.getJson(UrlUtil.convert(config.getUrl()), tag);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        if (!ResourceUpdates.URL.equals(config.getUrl()) && object.has("urls")) {
            List<Config> children = new ArrayList<>();
            for (Depot depot : Depot.arrayFrom(object.get("urls").toString())) {
                children.add(Config.find(UrlUtil.resolve(config.getUrl(), depot.getUrl()), depot.getName(), 0));
            }
            return new Discovery(List.of(), children);
        }
        if (!object.has("sites") || !object.get("sites").isJsonArray() || (!ResourceUpdates.URL.equals(config.getUrl()) && object.getAsJsonArray("sites").isEmpty())) {
            throw new IllegalArgumentException("Resource configuration has no sites");
        }
        JsonObject snapshot = VodConfig.searchSnapshot(object);
        List<Site> sites = register(config.getUrl(), snapshot.toString(), false);
        // Cache identities/configuration only; save() does not select this subscription.
        config.setJson(snapshot.toString());
        config.save();
        return new Discovery(sites, List.of());
    }

    public static synchronized List<Site> register(String url, String json, boolean bundled) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        if (!object.has("sites") || !object.get("sites").isJsonArray()) throw new IllegalArgumentException("Subscription has no sites");
        JsonObject copy = object.deepCopy();
        // Snapshot reconstruction (including history entry) never fetches remote array references.
        for (String field : List.of("headers", "proxy", "rules", "doh")) {
            com.google.gson.JsonArray inline = new com.google.gson.JsonArray();
            if (copy.has(field) && copy.get(field).isJsonArray()) {
                for (JsonElement entry : copy.getAsJsonArray(field)) if (entry.isJsonObject()) inline.add(entry);
            }
            copy.add(field, inline);
        }
        Map<String, String> originalKeys = new java.util.HashMap<>();
        java.util.Iterator<JsonElement> entries = copy.getAsJsonArray("sites").iterator();
        while (entries.hasNext()) {
            JsonElement entry = entries.next();
            if (!entry.isJsonObject()) continue;
            JsonObject site = entry.getAsJsonObject();
            String original = site.has("key") && site.get("key").isJsonPrimitive() ? site.get("key").getAsString() : site.toString();
            // Apply before namespacing keys, including providers whose visible name hides their category.
            if ("mobile".equals(BuildConfig.FLAVOR) && !com.fongmi.android.tv.api.policy.SourcePolicy.allowedSource(
                    site.has("name") ? site.get("name").getAsString() : "", original,
                    site.has("api") ? site.get("api").getAsString() : "")) {
                entries.remove();
                continue;
            }
            String key = bundled ? original : "search_" + Crypto.md5(url + "\u0000" + original);
            site.addProperty("key", key);
            originalKeys.put(key, original);
        }
        VodConfig context = VodConfig.searchContext(Config.create(0).url(url), copy);
        Map<String, Site> preferences = Site.findAll().stream().collect(java.util.stream.Collectors.toMap(Site::getKey, site -> site));
        for (Site site : context.getSites()) {
            site.sync(preferences.getOrDefault(site.getKey(), preferences.get(originalKeys.get(site.getKey()))));
        }
        List<Site> sites = List.copyOf(context.getSites());
        for (Site site : sites) contexts.put(site.getKey(), context);
        List<Site> previous = subscriptions.getOrDefault(url, List.of());
        java.util.Set<String> currentKeys = sites.stream().map(Site::getKey).collect(java.util.stream.Collectors.toSet());
        for (Site old : previous) if (!currentKeys.contains(old.getKey())) {
            contexts.remove(old.getKey());
            resourceIds.remove(old.getKey());
        }
        if (ResourceUpdates.URL.equals(url)) resourceIds.putAll(originalKeys);
        subscriptions.put(url, sites);
        RuleConfig.get().invalidate();
        return sites;
    }

    public static Site find(String key) {
        ensureLoaded();
        VodConfig context = contexts.get(key);
        return context == null ? new Site() : context.getSites().stream().filter(site -> site.getKey().equals(key)).findFirst().orElse(new Site());
    }

    public static VodConfig context(String key) {
        if (VodConfig.get().getSites().stream().anyMatch(site -> site.getKey().equals(key))) return VodConfig.get();
        ensureLoaded();
        return contexts.getOrDefault(key, VodConfig.get());
    }

    public static String resourceId(Site site) {
        ensureLoaded();
        Site current = find(site.getKey());
        return current.isEmpty() || !identity(current).equals(identity(site)) ? "" : resourceIds.getOrDefault(site.getKey(), "");
    }

    public static String identity(Site site) {
        JsonObject fields = App.gson().toJsonTree(site).getAsJsonObject();
        for (String field : List.of("key", "name", "searchable", "quickSearch", "changeable", "style", "hide", "indexs", "selected")) fields.remove(field);
        if (fields.has("header")) fields.add("header", App.gson().toJsonTree(new java.util.TreeMap<>(site.getHeader())));
        // Gson writes bean fields in stable order; include plugin, headers and extension, not just URL/name.
        return fields.toString();
    }

    public static List<com.fongmi.android.tv.bean.Rule> rules() {
        return contexts.values().stream().distinct().flatMap(context -> context.getRules().stream()).distinct().toList();
    }

    public static List<String> ads() {
        return contexts.values().stream().distinct().flatMap(context -> context.getAds().stream()).distinct().toList();
    }
}
