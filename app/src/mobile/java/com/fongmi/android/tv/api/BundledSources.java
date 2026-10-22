package com.fongmi.android.tv.api;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Config;
import com.github.catvod.utils.Prefers;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class BundledSources {

    private static final String ANIME_URL = "https://www.yingm.cc/dm/dm.json";

    private BundledSources() {}

    public static void seed() {
        Config vod = Config.vod();
        // Migrate the old built-in default once, so later manual selections remain respected.
        if (vod.isEmpty() || (!Prefers.getBoolean("anime_default_v1") && "assets://sources/vod.json".equals(vod.getUrl()))) {
            Config anime = Config.find(ANIME_URL, "动漫专用资源", 0);
            anime.setHome("csp_Dm84_3");
            anime.update();
        }
        Prefers.put("anime_default_v1", true);
        if (Config.live().isEmpty()) Config.find("assets://sources/live.json", "内置直播资源", 1).update();
    }

    public static List<Config> choices(int type) throws Exception {
        try (InputStream stream = App.get().getAssets().open("sources/catalog.json")) {
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            JsonObject object = App.gson().fromJson(json, JsonObject.class);
            JsonArray entries = object.getAsJsonArray(type == 0 ? "vod" : "live");
            List<Config> result = new ArrayList<>();
            for (JsonElement element : entries) {
                JsonObject entry = element.getAsJsonObject();
                result.add(Config.create(type).url(entry.get("url").getAsString()).name(entry.get("name").getAsString()));
            }
            return result;
        }
    }
}
