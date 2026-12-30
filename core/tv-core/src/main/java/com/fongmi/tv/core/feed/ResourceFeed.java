package com.fongmi.tv.core.feed;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;

/** One refresh builds a detached candidate. Sites are stored once, even for conditional requests. */
public final class ResourceFeed {
    private static final String INDEX = "_repositories";
    private static final String OWNER = "_repository";
    private static final List<String> REMOTE_ARRAYS = List.of("headers", "proxy", "rules", "doh");
    private static final int MAX_DEPTH = 8;
    private static final int MAX_REQUESTS = 128;
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    public interface Fetcher {
        Response get(String url, String etag, int remaining) throws Exception;
    }

    /** The request and byte budgets apply to the entire refresh, including optional files. */
    public static final class LimitExceededException extends IllegalArgumentException {
        public LimitExceededException(String message) {
            super(message);
        }
    }

    public record Response(String url, String etag, String body, int bytes) {
        public boolean unchanged() {
            return body == null;
        }
    }

    private final Fetcher fetcher;
    private final String subscription;
    private final JsonObject previous;
    private final JsonObject entries = new JsonObject();
    private final JsonArray sites = new JsonArray();
    private final Set<String> visiting = new HashSet<>();
    private final Set<String> keys = new HashSet<>();
    private int remaining = MAX_BYTES;
    private int requests;

    private ResourceFeed(String subscription, JsonObject previous, Fetcher fetcher) {
        this.subscription = subscription;
        this.previous = previous;
        this.fetcher = fetcher;
    }

    public static JsonObject refresh(String subscription, String url, JsonObject previous, Fetcher fetcher) throws Exception {
        String identity = string(previous, "_subscription");
        if (identity.isEmpty()) identity = digest(subscription);
        ResourceFeed feed = new ResourceFeed(identity, previous, fetcher);
        JsonObject result = feed.visit(url, 0);
        result.add("sites", feed.sites);
        result.addProperty("count", feed.sites.size());
        if (feed.entries.size() > 1) {
            // ETags are transport metadata. Only directory order and effective contents affect the version.
            JsonArray versions = new JsonArray();
            feed.entries.entrySet().forEach(entry -> {
                versions.add(entry.getKey());
                versions.add(entry.getValue().getAsJsonObject().get("digest"));
            });
            result.addProperty("version", digest(versions.toString()));
        }
        result.add(INDEX, feed.entries);
        result.addProperty("_subscription", identity);
        return result;
    }

    /** The untrusted wire format cannot supply repository identity or override the cache index. */
    public static String owner(JsonObject site) {
        return string(site, OWNER);
    }

    /** Legacy search records used the requested child address, even when HTTP redirected the feed. */
    public static String sourceAddress(JsonObject snapshot, String owner) {
        JsonObject entry = snapshot.getAsJsonObject(INDEX).getAsJsonObject(owner);
        String requested = string(entry, "requested");
        return requested.isEmpty() ? string(entry, "base") : requested;
    }

    public static JsonObject globals(JsonObject snapshot, String owner) {
        if (owner.isEmpty()) return snapshot;
        JsonObject entry = snapshot.getAsJsonObject(INDEX).getAsJsonObject(owner);
        return entry.getAsJsonObject("globals");
    }

    private JsonObject visit(String url, int depth) throws Exception {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("订阅子仓层数过多");
        String id = digest(url);
        if (visiting.contains(id)) throw new IllegalArgumentException("订阅子仓循环引用");
        if (entries.has(id)) return null;
        visiting.add(id);
        boolean root = depth == 0;
        JsonObject cached = cachedEntry(id);
        Response response = get(url, string(cached, "etag"));
        JsonObject data = response.unchanged() ? restore(cached, root ? "" : id) : null;
        if (response.unchanged() && data == null) response = get(url, "");
        String base;
        if (data == null) {
            if (response.unchanged()) throw new IllegalArgumentException("订阅未返回可用的缓存内容");
            JsonElement parsed = parse(response.body());
            if (!parsed.isJsonObject()) throw new IllegalArgumentException("订阅应为 JSON 对象");
            data = parsed.getAsJsonObject();
            base = response.url();
        } else {
            base = string(cached, "base");
        }
        data.remove(INDEX);
        data.remove("_subscription");
        if (!string(data, "msg").isEmpty()) {
            throw new IllegalArgumentException("订阅服务返回错误");
        }
        if (data.has("version") && (!data.get("version").isJsonPrimitive()
                || data.getAsJsonPrimitive("version").isBoolean() || string(data, "version").isEmpty())) {
            data.remove("version");
        }
        JsonArray children = array(data, "urls");
        JsonArray local = array(data, "sites");
        if (local.isEmpty() && children.isEmpty() && !(data.has("sites") && "0".equals(string(data, "count")))) {
            throw new IllegalArgumentException("订阅缺少有效站点或子仓");
        }
        data.remove("urls");
        data.remove("sites");
        data.remove("count");
        JsonObject entry = new JsonObject();
        entry.addProperty("base", base);
        if (!url.equals(base)) entry.addProperty("requested", url);
        entry.addProperty("etag", response.unchanged() ? string(cached, "etag") : response.etag());
        entry.add("urls", children);
        normalizeGlobals(data, base, entry);
        JsonArray normalized = new JsonArray();
        Set<String> localKeys = new HashSet<>();
        for (JsonElement element : local) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("站点配置格式错误");
            JsonObject site = element.getAsJsonObject();
            String original = string(site, "key");
            if (original.isEmpty() || string(site, "api").isEmpty()) throw new IllegalArgumentException("站点缺少 key 或 api");
            if (!localKeys.add(original)) continue;
            normalizeSite(site, base, string(data, "spider"));
            site.addProperty("key", original);
            site.remove(OWNER);
            if (!root) {
                site.addProperty(OWNER, id);
                site.addProperty("originalKey", original);
                site.addProperty("key", "repo_" + digest(subscription + "\0" + id + "\0" + original));
            }
            if (!keys.add(string(site, "key"))) throw new IllegalArgumentException("站点标识冲突");
            sites.add(site);
            normalized.add(site);
        }
        JsonObject content = data.deepCopy();
        content.add("sites", normalized);
        content.add("urls", children);
        String hash = digest(canonical(content).toString());
        entry.addProperty("digest", hash);
        entry.addProperty("count", normalized.size());
        if (!string(data, "version").isEmpty()) entry.add("version", data.get("version"));
        entry.addProperty("effectiveVersion", string(data, "version").isEmpty() ? hash : string(data, "version"));
        if (string(data, "version").isEmpty()) data.addProperty("version", hash);
        if (!root) entry.add("globals", data);
        entries.add(id, entry);
        for (JsonElement element : children) {
            String child = element.isJsonObject() ? string(element.getAsJsonObject(), "url") : text(element);
            if (child.isEmpty()) throw new IllegalArgumentException("子仓缺少地址");
            visit(remote(base, child), depth + 1);
        }
        visiting.remove(id);
        return data;
    }

    private JsonObject cachedEntry(String id) {
        if (previous == null || !previous.has(INDEX) || !previous.get(INDEX).isJsonObject()) return null;
        JsonElement entry = previous.getAsJsonObject(INDEX).get(id);
        return entry != null && entry.isJsonObject() ? entry.getAsJsonObject() : null;
    }

    // Rebuild a single warehouse from the last committed snapshot. Never reuse child entries blindly.
    private JsonObject restore(JsonObject entry, String owner) {
        if (entry == null || string(entry, "base").isEmpty() || !entry.has("urls") || !entry.has("count")) return null;
        if (!previous.has("sites") || !previous.get("sites").isJsonArray()) return null;
        if (!owner.isEmpty() && !entry.has("globals")) return null;
        JsonObject data = new JsonObject();
        globals(previous, owner).entrySet().forEach(field -> {
            if (!List.of(INDEX, "sites", "count", "version").contains(field.getKey())) {
                data.add(field.getKey(), field.getValue().deepCopy());
            }
        });
        JsonArray local = new JsonArray();
        for (JsonElement item : previous.getAsJsonArray("sites")) {
            JsonObject site = item.getAsJsonObject();
            if (!owner(site).equals(owner)) continue;
            JsonObject copy = site.deepCopy();
            if (!owner.isEmpty()) copy.add("key", copy.remove("originalKey"));
            local.add(copy);
        }
        if (local.size() != entry.get("count").getAsInt()) return null;
        data.add("sites", local);
        data.addProperty("count", local.size());
        data.add("urls", entry.get("urls").deepCopy());
        if (entry.has("version") && !entry.get("version").isJsonNull()) data.add("version", entry.get("version"));
        if (entry.has("references")) entry.getAsJsonObject("references").entrySet()
                .forEach(field -> data.add(field.getKey(), field.getValue().deepCopy()));
        return data;
    }

    private void normalizeGlobals(JsonObject data, String base, JsonObject entry) throws Exception {
        for (String field : List.of("spider", "wallpaper", "logo")) resolveField(data, field, base, true);
        if (data.has("parses") && data.get("parses").isJsonObject()) {
            JsonArray parsers = new JsonArray();
            parsers.add(data.get("parses"));
            data.add("parses", parsers);
        }
        for (JsonElement item : array(data, "parses")) {
            if (!item.isJsonObject()) throw new IllegalArgumentException("解析器配置格式错误");
            JsonObject parser = item.getAsJsonObject();
            resolveField(parser, "url", base, List.of("", "0", "1").contains(string(parser, "type")));
        }
        JsonObject references = new JsonObject();
        for (String field : REMOTE_ARRAYS) {
            if (!data.has(field) || data.get(field).isJsonNull()) continue;
            JsonArray source = new JsonArray();
            if (data.get(field).isJsonArray()) source = data.getAsJsonArray(field);
            else source.add(data.get(field));
            JsonArray inline = new JsonArray();
            for (JsonElement item : source) {
                if (item.isJsonObject()) {
                    inline.add(item);
                    continue;
                }
                String link = text(item);
                if (!isRuleReference(link)) continue;
                // Keep the original order and retry unavailable rule files even after a 304.
                references.add(field, source);
                appendOptionalRules(inline, base, link);
            }
            data.add(field, inline);
        }
        if (!references.isEmpty()) entry.add("references", references);
    }

    private static boolean isRuleReference(String value) {
        // TVBox and tvadmin can include bare host patterns in proxy arrays.
        String path = value.split("[?#]", 2)[0];
        return value.startsWith("?") || path.contains("/") || path.toLowerCase(Locale.ROOT).endsWith(".json");
    }

    private void appendOptionalRules(JsonArray rules, String base, String link) throws Exception {
        try {
            Response response = get(remote(base, link), "");
            if (response.unchanged()) return;
            JsonElement list = parse(response.body());
            if (!list.isJsonArray()) return;
            for (JsonElement rule : list.getAsJsonArray()) {
                if (rule.isJsonObject()) rules.add(rule);
            }
        } catch (InterruptedException | CancellationException | LimitExceededException fatal) {
            throw fatal;
        } catch (Exception unavailable) {
            // A failed optional file must not discard sibling rules or valid sites.
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        }
    }

    private static void normalizeSite(JsonObject site, String base, String spider) {
        if (string(site, "jar").isEmpty() && !spider.isEmpty()) site.addProperty("jar", spider);
        for (String field : List.of("jar", "api", "playUrl")) resolveField(site, field, base, true);
        resolveField(site, "ext", base, false);
        for (String flag : List.of("searchable", "quickSearch", "changeable")) {
            if (!site.has(flag) || site.get(flag).isJsonNull()) site.addProperty(flag, 1);
            else if (site.get(flag).isJsonPrimitive() && site.getAsJsonPrimitive(flag).isBoolean()) {
                site.addProperty(flag, site.get(flag).getAsBoolean() ? 1 : 0);
            }
        }
    }

    private static void resolveField(JsonObject data, String field, String base, boolean path) {
        String value = string(data, field);
        if (value.isEmpty() || value.startsWith("csp_") || value.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*")) return;
        if (!path && !value.startsWith("./") && !value.startsWith("../") && !value.startsWith("/")) return;
        if ("api".equals(field) && !value.contains("/") && !value.contains(".")) return;
        // Keep script arguments and optional ;md5; suffix byte-for-byte.
        int end = value.length();
        for (String separator : List.of("?", "#", ";md5;")) {
            int position = value.indexOf(separator);
            if (position >= 0) end = Math.min(end, position);
        }
        String relative = value.substring(0, end);
        if (!relative.isEmpty()) data.addProperty(field, URI.create(base).resolve(relative).toString() + value.substring(end));
    }

    private static String remote(String base, String value) {
        // java.net.URI.resolve("?x") drops the final path segment, unlike a browser.
        URI uri = value.startsWith("?") ? URI.create(base.split("[?#]", 2)[0] + value) : URI.create(base).resolve(value);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("远程子仓和外部规则仅支持 HTTP 或 HTTPS");
        }
        String url = uri.toString();
        return url.split("#", 2)[0];
    }

    private Response get(String url, String etag) throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (++requests > MAX_REQUESTS || remaining <= 0) throw new LimitExceededException("订阅请求或数据量过多");
        Response response = fetcher.get(url, etag, remaining);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (response.bytes() < 0 || response.bytes() > remaining) throw new LimitExceededException("订阅内容过大");
        remaining -= response.bytes();
        return response;
    }

    private static JsonElement parse(String body) {
        try {
            return JsonParser.parseString(body);
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("订阅不是有效的 JSON");
        }
    }

    private static JsonArray array(JsonObject data, String name) {
        JsonElement value = data.get(name);
        if (value == null) return new JsonArray();
        if (!value.isJsonArray()) throw new IllegalArgumentException("订阅字段应为数组 " + name);
        return value.getAsJsonArray();
    }

    static String string(JsonObject data, String field) {
        return data == null ? "" : text(data.get(field));
    }

    private static String text(JsonElement value) {
        return value != null && value.isJsonPrimitive() ? value.getAsString().trim() : "";
    }

    static JsonElement canonical(JsonElement element) {
        if (element.isJsonArray()) {
            JsonArray array = new JsonArray();
            for (JsonElement item : element.getAsJsonArray()) array.add(canonical(item));
            return array;
        }
        if (!element.isJsonObject()) return element;
        JsonObject object = new JsonObject();
        new TreeMap<>(element.getAsJsonObject().asMap()).forEach((key, value) -> object.add(key, canonical(value)));
        return object;
    }

    /** Shared stable SHA-256 for opaque addresses and canonical feed contents. */
    public static String digest(String content) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : bytes) hex.append(Integer.toHexString(256 + (value & 255)).substring(1));
            return hex.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }
}
