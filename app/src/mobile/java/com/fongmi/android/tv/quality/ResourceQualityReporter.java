package com.fongmi.android.tv.quality;

import android.util.AtomicFile;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Task;
import com.github.catvod.net.OkHttp;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Anonymous bounded observations. Upload failure never blocks search or playback. */
public final class ResourceQualityReporter {
    private static final int MAX_EVENTS = 200;
    private static final long RETRY_MS = TimeUnit.MINUTES.toMillis(15);
    private static long nextUpload;

    private ResourceQualityReporter() {}

    public static void search(Site site, boolean success, long durationMs, int resultCount, int matchedCount, Double relevance) {
        JsonObject event = base(site, "search", success, durationMs);
        if (event == null) return;
        event.addProperty("resultCount", Math.max(0, Math.min(10000, resultCount)));
        event.addProperty("matchedCount", Math.max(0, Math.min(Math.min(10000, resultCount), matchedCount)));
        event.addProperty("relevanceVersion", 1);
        if (success && resultCount > 0 && relevance != null && Double.isFinite(relevance)
                && relevance >= 0 && relevance <= 1) event.addProperty("relevanceScore", relevance);
        enqueue(event);
    }

    public static void playback(Site site, PlaybackQualitySession.Snapshot sample) {
        if (!sample.reportable()) return;
        JsonObject event = base(site, "playback", sample.success(), sample.durationMs());
        if (event == null) return;
        if (sample.success()) event.addProperty("startupMs", sample.startupMs());
        event.addProperty("error", sample.error());
        event.addProperty("watchMs", sample.watchMs());
        event.addProperty("bufferMs", sample.bufferMs());
        event.addProperty("bufferCount", sample.bufferCount());
        enqueue(event);
    }

    private static JsonObject base(Site site, String kind, boolean success, long durationMs) {
        if (Setting.isIncognito()) return null;
        String resourceId = SearchSources.resourceId(site);
        if (resourceId.isEmpty()) return null;
        JsonObject event = new JsonObject();
        event.addProperty("id", UUID.randomUUID().toString());
        event.addProperty("resourceId", resourceId);
        event.addProperty("kind", kind);
        event.addProperty("success", success);
        event.addProperty("durationMs", Math.max(0, Math.min(TimeUnit.HOURS.toMillis(24), durationMs)));
        return event;
    }

    private static AtomicFile file() {
        return new AtomicFile(new File(App.get().getCacheDir(), "resource-quality-pending.json"));
    }

    private static JsonArray read() {
        try {
            return JsonParser.parseString(new String(file().readFully(), StandardCharsets.UTF_8)).getAsJsonArray();
        } catch (Exception e) {
            return new JsonArray();
        }
    }

    private static void save(JsonArray events) {
        java.io.FileOutputStream stream = null;
        AtomicFile target = file();
        try {
            stream = target.startWrite();
            stream.write(events.toString().getBytes(StandardCharsets.UTF_8));
            target.finishWrite(stream);
        } catch (Exception e) {
            if (stream != null) target.failWrite(stream);
            android.util.Log.w("ResourceQuality", "Cannot save observations", e);
        }
    }

    private static void enqueue(JsonObject event) {
        Task.executeSerial(() -> {
            if (Setting.isIncognito()) return;
            JsonArray pending = read();
            // Do not let removed resources poison a whole future batch.
            var enabled = SearchSources.initialSites().stream().map(SearchSources::resourceId)
                    .collect(java.util.stream.Collectors.toSet());
            JsonArray current = new JsonArray();
            for (var item : pending) if (enabled.contains(item.getAsJsonObject().get("resourceId").getAsString())) current.add(item);
            current.add(event);
            while (current.size() > MAX_EVENTS) current.remove(0);
            save(current);
            long now = android.os.SystemClock.elapsedRealtime();
            if (now < nextUpload) return;
            nextUpload = now + RETRY_MS;
            // Briefly collect concurrent source completions into one bounded request.
            Task.schedule(() -> Task.executeSerial(() -> {
                JsonArray queued = read();
                if (!queued.isEmpty()) Task.submit(() -> upload(queued));
            }), 2, TimeUnit.SECONDS);
        });
    }

    private static void upload(JsonArray pending) {
        if (Setting.isIncognito()) return;
        JsonArray batch = new JsonArray();
        for (int i = 0; i < Math.min(20, pending.size()); i++) batch.add(pending.get(i));
        JsonObject body = new JsonObject();
        body.add("events", batch);
        okhttp3.HttpUrl endpoint = okhttp3.HttpUrl.get(ResourceUpdates.URL).newBuilder().addPathSegment("quality").build();
        okhttp3.Request request = new okhttp3.Request.Builder().url(endpoint)
                .post(okhttp3.RequestBody.create(okhttp3.MediaType.get("application/json"), body.toString())).build();
        okhttp3.Call call = OkHttp.client().newCall(request);
        call.timeout().timeout(5, TimeUnit.SECONDS);
        try (okhttp3.Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null
                    || !JsonParser.parseString(response.body().string()).getAsJsonObject().get("accepted").getAsBoolean()) {
                android.util.Log.w("ResourceQuality", "Upload pending, HTTP " + response.code());
                return;
            }
            Task.executeSerial(() -> {
                var sent = new java.util.HashSet<String>();
                for (var item : batch) sent.add(item.getAsJsonObject().get("id").getAsString());
                JsonArray remaining = new JsonArray();
                for (var item : read()) if (!sent.contains(item.getAsJsonObject().get("id").getAsString())) remaining.add(item);
                save(remaining);
                if (!remaining.isEmpty() && !Setting.isIncognito()) Task.submit(() -> upload(remaining));
                else nextUpload = 0;
            });
        } catch (Exception e) {
            android.util.Log.w("ResourceQuality", "Upload pending: " + e.getMessage());
        }
    }
}
