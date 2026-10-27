package com.fongmi.android.tv.playback;

import android.content.Context;
import android.content.SharedPreferences;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.search.TitleGroups;
import com.fongmi.android.tv.setting.Setting;
import com.github.catvod.utils.Trans;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/** Persist navigation identities, never playback URLs, episodes or plugin configuration. */
public final class PlaybackSources {

    public static String title(String name) {
        return TitleGroups.titleKey(Trans.t2s(name));
    }

    private static SharedPreferences preferences() {
        return App.get().getSharedPreferences("playback_sources", Context.MODE_PRIVATE);
    }

    private static String key(int cid, String name) {
        return cid + ":" + title(name);
    }

    public static List<Vod> load(int cid, String name) {
        List<Vod> items = new ArrayList<>();
        if (title(name).isEmpty()) return items;
        String legacyKey = cid + ":" + TitleGroups.normalize(Trans.t2s(name));
        String saved = preferences().getString(key(cid, name), null);
        if (saved == null) saved = preferences().getString(legacyKey, "[]");
        JsonArray choices = JsonParser.parseString(saved).getAsJsonArray();
        for (JsonElement element : choices) {
            JsonObject choice = element.getAsJsonObject();
            Site site = VodConfig.get().getSite(choice.get("key").getAsString());
            if (site.isEmpty()) continue;
            Vod item = new Vod();
            item.setSite(site);
            item.setId(choice.get("id").getAsString());
            item.setName(choice.get("name").getAsString());
            items.add(item);
        }
        return items;
    }

    public static void save(int cid, String name, List<Vod> items) {
        if (Setting.isIncognito() || items.size() < 2 || title(name).isEmpty()) return;
        JsonArray choices = new JsonArray();
        for (Vod item : items) {
            JsonObject choice = new JsonObject();
            choice.addProperty("key", item.getSiteKey());
            choice.addProperty("id", item.getId());
            choice.addProperty("name", item.getName());
            choices.add(choice);
        }
        preferences().edit().putString(key(cid, name), choices.toString()).apply();
    }
}
