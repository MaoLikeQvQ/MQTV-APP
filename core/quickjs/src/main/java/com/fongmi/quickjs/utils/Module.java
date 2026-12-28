package com.fongmi.quickjs.utils;

import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Asset;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

public class Module {

    private static final int MAX_SIZE = 50;
    private final Function<String, String> source;
    private volatile Map<String, String> cache = newCache();

    public Module() {
        this(Module::read);
    }

    Module(Function<String, String> source) {
        this.source = source;
    }

    private static Map<String, String> newCache() {
        return Collections.synchronizedMap(new LinkedHashMap<>(MAX_SIZE, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                return size() > MAX_SIZE;
            }
        });
    }

    /** Legacy callers get an isolated cache. The host shares one per subscription. */
    @Deprecated
    public static Module get() {
        return new Module();
    }

    private static String read(String name) {
        if (name.startsWith("http")) return OkHttp.string(name);
        if (name.startsWith("assets")) return Asset.read(name);
        if (name.startsWith("lib/")) return Asset.read("js/" + name);
        return null;
    }

    public String fetch(String name) {
        Map<String, String> current = cache;
        String content = current.get(name);
        if (content != null) return content;
        content = source.apply(name);
        if (content != null && !content.isEmpty()) current.put(name, content);
        return content;
    }

    public void remove(String name) {
        cache.remove(name);
    }

    public void clear() {
        // A request already in flight may only write to the old cache.
        cache = newCache();
    }
}
