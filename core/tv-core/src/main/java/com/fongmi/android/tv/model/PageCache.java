package com.fongmi.android.tv.model;

import android.util.AtomicFile;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Result;
import com.github.catvod.utils.Crypto;
import com.google.gson.JsonParser;
import com.google.gson.JsonObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Successful mobile listing responses, independent of image/plugin caches. */
public final class PageCache {
    public static final long MAX_AGE = TimeUnit.DAYS.toMillis(1);
    private static final int MAX_ENTRIES = 240;

    private PageCache() {}
    public record Entry(Result result, long savedAt, long requestMs, String origin) {
        public boolean fresh() {
            return fresh(MAX_AGE);
        }

        public boolean fresh(long ttl) {
            long age = System.currentTimeMillis() - savedAt;
            return age >= 0 && age < ttl;
        }
    }

    private static File directory() {
        return new File(App.get().getCacheDir(), "vod-pages");
    }

    private static AtomicFile file(String key) {
        return new AtomicFile(new File(directory(), Crypto.md5(key) + ".json"));
    }

    public static synchronized void remove(String key) {
        file(key).delete();
    }

    public static synchronized Entry read(String key) {
        try {
            var json = JsonParser.parseString(new String(file(key).readFully(), StandardCharsets.UTF_8)).getAsJsonObject();
            Result result = App.gson().fromJson(json.get("result"), Result.class);
            return result == null ? null : new Entry(result, json.get("savedAt").getAsLong(), json.has("requestMs") ? json.get("requestMs").getAsLong() : -1,
                    json.has("origin") ? json.get("origin").getAsString() : "");
        } catch (Exception e) {
            return null;
        }
    }

    public static void write(String key, Result result) {
        write(key, result, -1);
    }

    public static void write(String key, Result result, long requestMs) {
        write(key, result, requestMs, "");
    }

    public static synchronized void write(String key, Result result, long requestMs, String origin) {
        // Empty responses can be plugin failures disguised as success; preserve the last useful page.
        if (result == null || (result.getList().isEmpty() && result.getTypes().isEmpty())) return;
        File folder = directory();
        if (!folder.exists() && !folder.mkdirs()) return;
        AtomicFile target = file(key);
        java.io.FileOutputStream stream = null;
        try {
            JsonObject json = new JsonObject();
            json.addProperty("savedAt", System.currentTimeMillis());
            json.addProperty("requestMs", requestMs);
            if (!origin.isEmpty()) json.addProperty("origin", origin);
            JsonObject payload = App.gson().toJsonTree(result).getAsJsonObject();
            // Native listings need only card data. Some CMS feeds also return full playback links.
            if (!origin.isEmpty() || requestMs >= 0) {
                payload.remove("header");
                payload.remove("url");
                payload.remove("playUrl");
                if (payload.has("list")) for (var element : payload.getAsJsonArray("list")) {
                    JsonObject video = element.getAsJsonObject();
                    video.remove("site");
                    if (!origin.isEmpty()) {
                        video.remove("vod_play_url");
                        video.remove("vod_play_from");
                        video.remove("vodFlags");
                    }
                }
            }
            json.add("result", payload);
            stream = target.startWrite();
            stream.write(json.toString().getBytes(StandardCharsets.UTF_8));
            target.finishWrite(stream);
            File[] files = folder.listFiles((dir, name) -> name.endsWith(".json"));
            if (files != null && files.length > MAX_ENTRIES) {
                java.util.Arrays.sort(files, java.util.Comparator.comparingLong(File::lastModified));
                for (int i = 0; i < files.length - MAX_ENTRIES; i++) new AtomicFile(files[i]).delete();
            }
        } catch (Exception e) {
            if (stream != null) target.failWrite(stream);
            android.util.Log.w("PageCache", "Cannot save listing cache", e);
        }
    }
}
