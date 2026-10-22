package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.impl.Callback;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Run only inside a disposable emulator. Host enforces a process-level timeout. */
public class SourceProbe extends Instrumentation {
    private Bundle args;
    private final JsonObject report = new JsonObject();
    private long start;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments;
        start();
    }

    private void checkpoint(String stage) {
        report.addProperty("stage", stage);
        report.addProperty("elapsedMs", SystemClock.elapsedRealtime() - start);
        Bundle data = new Bundle();
        data.putString("probe", report.toString());
        sendStatus(0, data);
    }

    private JsonArray search(Spider spider, String keyword) throws Exception {
        JsonElement raw = JsonParser.parseString(spider.searchContent(keyword, false));
        if (!raw.isJsonObject() || !raw.getAsJsonObject().has("list")
                || !raw.getAsJsonObject().get("list").isJsonArray()) {
            throw new IllegalStateException("InvalidSearchList");
        }
        return raw.getAsJsonObject().getAsJsonArray("list");
    }

    private JsonObject match(JsonArray list, String keyword) {
        for (JsonElement item : list) {
            if (!item.isJsonObject()) continue;
            JsonObject video = item.getAsJsonObject();
            if (video.has("vod_name") && video.has("vod_id")
                    && video.get("vod_name").getAsString().contains(keyword)) return video;
        }
        return null;
    }

    @Override public void onStart() {
        if (args.containsKey("nativeEngine")) {
            NativeCompatProbe.run(this, args);
            return;
        }
        if (args.containsKey("uiConfig")) {
            PlaybackUiProbe.run(this, args);
            return;
        }
        start = SystemClock.elapsedRealtime();
        report.addProperty("key", args.getString("key"));
        try {
            checkpoint("config_loading");
            CountDownLatch ready = new CountDownLatch(1);
            boolean[] loaded = {false};
            Config config = Config.create(0, args.getString("config"));
            VodConfig.load(config, new Callback() {
                @Override public void success() { loaded[0] = true; ready.countDown(); }
                @Override public void error(String ignored) { ready.countDown(); }
            });
            if (!ready.await(15, TimeUnit.SECONDS) || !loaded[0]) throw new IllegalStateException("ConfigLoadFailed");
            Site site = VodConfig.get().getSite(args.getString("key"));
            checkpoint("plugin_initializing");
            Spider spider = site.spider();
            if (spider instanceof SpiderNull) throw new IllegalStateException("SpiderNull");
            report.addProperty("pluginInitialized", true);
            checkpoint("searching");
            String keyword = "海贼王";
            JsonArray list = search(spider, keyword);
            JsonObject hit = match(list, keyword);
            report.addProperty("firstSearchCount", list.size());
            if (hit == null) {
                keyword = "庆余年";
                list = search(spider, keyword);
                hit = match(list, keyword);
            }
            report.addProperty("searchCount", list.size());
            report.addProperty("keyword", keyword);
            report.addProperty("matched", hit != null);
            if (hit != null) {
                report.addProperty("title", hit.get("vod_name").getAsString());
                checkpoint("negative_control");
                JsonArray negative = search(spider, "资源检测无匹配词a91f83c27");
                report.addProperty("negativeCount", negative.size());
                checkpoint("repeat_search");
                report.addProperty("repeatMatched", match(search(spider, keyword), keyword) != null);
                checkpoint("detail");
                String id = hit.get("vod_id").getAsString();
                JsonObject detail = JsonParser.parseString(spider.detailContent(List.of(id))).getAsJsonObject();
                JsonArray videos = detail.getAsJsonArray("list");
                JsonObject video = null;
                if (videos != null) for (JsonElement v : videos) {
                    JsonObject o = v.getAsJsonObject();
                    if (o.has("vod_id") && id.equals(o.get("vod_id").getAsString())) { video = o; break; }
                }
                report.addProperty("detailIdMatched", video != null);
                // Some spiders expand an ID during detail lookup. Keep the identity
                // check visible, but allow an exact title match as the app does.
                if (video == null && videos != null) for (JsonElement v : videos) {
                    JsonObject o = v.getAsJsonObject();
                    if (o.has("vod_name") && hit.get("vod_name").getAsString().equals(o.get("vod_name").getAsString())) {
                        video = o;
                        report.addProperty("detailExactTitleMatched", true);
                        break;
                    }
                }
                if (video != null && video.has("vod_play_url")) {
                    String[] groups = video.get("vod_play_url").getAsString().split("\\$\\$\\$");
                    String[] flags = video.has("vod_play_from") ? video.get("vod_play_from").getAsString().split("\\$\\$\\$") : new String[0];
                    String[] episodes = groups[0].split("#");
                    report.addProperty("firstLineEpisodes", episodes.length);
                    String[] ep = episodes[0].split("\\$", 2);
                    if (ep.length == 2) {
                        checkpoint("player");
                        JsonObject player = JsonParser.parseString(spider.playerContent(flags.length > 0 ? flags[0] : "", ep[1], VodConfig.get().getFlags())).getAsJsonObject();
                        report.addProperty("playerReturned", player.has("url") && !player.get("url").getAsString().isEmpty());
                        // POST transient signed/proxy URLs to host for bounded media probing.
                        JsonObject payload = new JsonObject();
                        payload.addProperty("key", site.getKey());
                        payload.add("player", player);
                        HttpURLConnection conn = (HttpURLConnection) new URL(args.getString("callback")).openConnection();
                        conn.setConnectTimeout(3000); conn.setReadTimeout(15000);
                        conn.setRequestMethod("POST"); conn.setDoOutput(true);
                        conn.setRequestProperty("Content-Type", "application/json");
                        conn.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));
                        report.addProperty("mediaCallbackHttp", conn.getResponseCode());
                        conn.disconnect();
                    }
                }
            }
            checkpoint("completed");
        } catch (Throwable e) {
            report.addProperty("error", e.getClass().getSimpleName());
            // Avoid retaining source URLs or credentials in exception text.
            if (List.of("InvalidSearchList", "ConfigLoadFailed", "SpiderNull").contains(e.getMessage() == null ? "" : e.getMessage())) {
                report.addProperty("reason", e.getMessage());
            }
        }
        report.addProperty("elapsedMs", SystemClock.elapsedRealtime() - start);
        Bundle result = new Bundle();
        result.putString("probe", report.toString());
        finish(0, result);
    }
}
