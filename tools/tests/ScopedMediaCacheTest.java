package com.fongmi.android.tv.player.exo;

import androidx.media3.datasource.cache.Cache;

import com.fongmi.android.tv.player.media.MediaCacheKey;

import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class ScopedMediaCacheTest {

    public static void main(String[] args) throws Exception {
        Set<String> files = new HashSet<>();
        Cache cache = (Cache) Proxy.newProxyInstance(Cache.class.getClassLoader(), new Class<?>[]{Cache.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("getKeys")) return files;
                    String key = (String) values[0];
                    if (key.contains("token")) throw new AssertionError("raw query stored in cache key");
                    switch (method.getName()) {
                        case "startFile" -> files.add(key);
                        case "removeResource" -> files.remove(key);
                        case "isCached" -> { return files.contains(key); }
                        default -> {
                            if (!files.contains(key)) throw new AssertionError("key mismatch at " + method);
                        }
                    }
                    return null;
                });
        String uri = "https://media.example/video.mp4?token=sample";
        String segment = "https://media.example/part.ts?token=sample";
        var preload = new ScopedMediaCache(cache, MediaCacheKey.forItem("sourceA", uri, Map.of()));
        var playback = new ScopedMediaCache(cache, MediaCacheKey.forItem("sourceA", uri, Map.of()));
        var other = new ScopedMediaCache(cache, MediaCacheKey.forItem("sourceB", uri, Map.of()));
        for (String item : new String[]{uri, segment}) {
            preload.startFile(item, 0, 1024);
            preload.applyContentMetadataMutations(item, null);
            playback.startReadWriteNonBlocking(item, 128, 512);
            playback.startReadWrite(item, 0, 1024);
            playback.getContentMetadata(item);
            if (!playback.isCached(item, 128, 512) || other.isCached(item, 0, 1)) throw new AssertionError();
            other.removeResource(item);
        }
        if (playback.getKeys().size() != 2 || !other.getKeys().isEmpty()) throw new AssertionError();
        for (String key : playback.getKeys()) playback.removeResource(key);
        if (!files.isEmpty()) throw new AssertionError("removal did not use original key");
        System.out.println("PASS: Media3 Cache interface, prefetch and playback key parity across reads and metadata");
    }
}
