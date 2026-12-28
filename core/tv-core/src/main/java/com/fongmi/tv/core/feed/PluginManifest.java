package com.fongmi.tv.core.feed;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URI;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import static com.fongmi.tv.core.feed.ResourceFeed.string;

/** Metadata for a local decision. No download, class loading or trust flag from the feed. */
public record PluginManifest(String digest, List<String> sources, List<String> kinds, int count) {

    public static PluginManifest inspect(String address, JsonObject snapshot, Predicate<String> builtIn) {
        Builder builder = new Builder(address, snapshot);
        for (JsonElement item : snapshot.getAsJsonArray("sites")) {
            JsonObject site = item.getAsJsonObject();
            String owner = ResourceFeed.owner(site);
            JsonObject globals = ResourceFeed.globals(snapshot, owner);
            if (builder.visited.add(owner)) builder.repository(owner, globals);
            String api = string(site, "api");
            String jar = string(site, "jar");
            if (jar.isEmpty()) jar = string(globals, "spider");
            if (externalSite(site, builtIn)) {
                JsonObject fields = site.deepCopy();
                // A rename, layout preference or search toggle does not change what will run.
                for (String key : List.of("name", "style", "searchable", "quickSearch", "changeable", "hide", "indexs"))
                    fields.remove(key);
                fields.addProperty("jar", jar);
                String kind = api.contains(".py") ? "Python" : api.contains(".js") ? "JavaScript" : "JAR";
                builder.add(owner, kind, fields);
                builder.source(api);
                builder.source(jar);
                builder.source(string(site, "ext"));
                if (!jar.isEmpty()) builder.kinds.add("JAR");
            } else {
                if (builder.jarParsers.contains(owner) && !jar.isEmpty()) {
                    builder.source(jar);
                    builder.add(owner, "JAR", reference(site, "jar", jar));
                }
                for (String field : List.of("click", "playUrl")) {
                    String script = string(site, field);
                    if (!script.isEmpty() && (field.equals("click") || javascript(script)))
                        builder.add(owner, "JavaScript", reference(site, field, script));
                }
            }
        }
        return builder.build();
    }

    public static boolean externalSite(JsonObject site, Predicate<String> builtIn) {
        String api = string(site, "api");
        if (builtIn.test(api)) return false;
        return type(site) == 3 || api.startsWith("csp_") || api.matches(".*\\.(js|py)(?:$|[?;#].*)");
    }

    public static boolean externalParser(JsonObject parser) {
        return type(parser) == 2 || type(parser) == 3 || javascript(string(parser, "url"));
    }

    /** Preserve ordinary CMS and non-executable rules in a denied or pending subscription. */
    public static JsonObject passive(JsonObject value) {
        if (!value.has("jar") && !value.has("script") && !value.has("click") && !javascript(string(value, "playUrl")))
            return value;
        JsonObject copy = value.deepCopy();
        copy.remove("jar");
        copy.remove("script");
        copy.remove("click");
        if (javascript(string(copy, "playUrl"))) copy.remove("playUrl");
        return copy;
    }

    private static boolean javascript(String value) {
        return value.regionMatches(true, 0, "javascript:", 0, 11);
    }

    private static int type(JsonObject item) {
        JsonElement value = item.get("type");
        if (value == null || value.isJsonNull()) return 0;
        return (int) value.getAsDouble();
    }

    private static JsonObject reference(JsonObject site, String field, String value) {
        JsonObject entry = new JsonObject();
        entry.addProperty("key", string(site, "key"));
        entry.addProperty(field, value);
        return entry;
    }

    private static final class Builder {
        private final Set<String> visited = new HashSet<>();
        private final Set<String> jarParsers = new HashSet<>();
        private final Set<String> sources = new LinkedHashSet<>();
        private final Set<String> kinds = new LinkedHashSet<>();
        private final Set<String> declarations = new TreeSet<>();
        private final String address;
        private final JsonObject snapshot;

        Builder(String address, JsonObject snapshot) {
            this.address = address;
            this.snapshot = snapshot;
            source(address);
        }

        void repository(String owner, JsonObject globals) {
            if (globals.has("parses") && globals.get("parses").isJsonArray()) {
                for (JsonElement item : globals.getAsJsonArray("parses")) {
                    JsonObject parser = item.getAsJsonObject();
                    if (!externalParser(parser)) continue;
                    if (type(parser) == 2 || type(parser) == 3) {
                        jarParsers.add(owner);
                        add(owner, "JAR", parser);
                    } else add(owner, "JavaScript", parser);
                }
            }
            if (globals.has("rules") && globals.get("rules").isJsonArray()) {
                for (JsonElement item : globals.getAsJsonArray("rules")) {
                    if (!item.isJsonObject()) continue;
                    JsonElement scripts = item.getAsJsonObject().get("script");
                    if (scripts != null && scripts.isJsonArray() && !scripts.getAsJsonArray().isEmpty())
                        add(owner, "JavaScript", item.getAsJsonObject());
                }
            }
        }

        void source(String value) {
            try {
                URI uri = URI.create(value.split(";md5;", 2)[0]);
                if (uri.getHost() != null) sources.add(uri.getHost());
                else if ("file".equalsIgnoreCase(uri.getScheme())) sources.add("本地文件");
            } catch (IllegalArgumentException ignored) {
                // Extensions can be inline JSON. Never send raw extension data, paths or tokens to the UI.
            }
        }

        void add(String owner, String kind, JsonObject fields) {
            String base = "";
            if (snapshot.has("_repositories")) {
                JsonObject repositories = snapshot.getAsJsonObject("_repositories");
                String id = owner.isEmpty() ? ResourceFeed.digest(address) : owner;
                if (repositories.has(id)) base = string(repositories.getAsJsonObject(id), "base");
            }
            source(base);
            kinds.add(kind);
            JsonArray entry = new JsonArray();
            entry.add(owner);
            entry.add(base);
            entry.add(kind);
            entry.add(ResourceFeed.canonical(fields));
            declarations.add(ResourceFeed.digest(entry.toString()));
        }

        PluginManifest build() {
            if (declarations.isEmpty()) return null;
            String digest = ResourceFeed.digest(address + "\u0000" + String.join("", declarations));
            return new PluginManifest(digest, List.copyOf(sources), List.copyOf(kinds), declarations.size());
        }
    }
}
