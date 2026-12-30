package com.fongmi.android.tv.playback;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.content.SharedPreferences;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.NetdiskAccess;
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

    private static final long MAX_AGE = java.util.concurrent.TimeUnit.HOURS.toMillis(24);

    private static void add(List<Vod> items, String title, String key, String id, String name) {
        if (id == null || id.isBlank() || name == null || !title(name).equals(title)) return;
        Site site = VodConfig.get().getSite(key);
        if (site.isEmpty() || !NetdiskAccess.sourceAllowed(site.getName(), site.getKey(), site.getApi())) return;
        if (items.stream().anyMatch(item -> item.getSiteKey().equals(key) && item.getId().equals(id))) return;
        Vod item = new Vod();
        item.setSite(site);
        item.setId(id);
        item.setName(name);
        items.add(item);
    }

    public static List<Vod> available(Intent request, String name) {
        List<Vod> items = new ArrayList<>();
        String title = title(name);
        if (title.isEmpty()) return items;
        ArrayList<Bundle> choices = request.getParcelableArrayListExtra("playbackChoices");
        if (choices != null) for (Bundle choice : choices)
            add(items, title, choice.getString("key", ""), choice.getString("id"), choice.getString("name"));
        if (Setting.isIncognito()) return items;
        int cid = VodConfig.getCid();
        String entry = key(cid, name);
        String saved = preferences().getString(entry, "");
        if (!saved.isEmpty()) try {
            JsonObject json = JsonParser.parseString(saved).getAsJsonObject();
            long age = System.currentTimeMillis() - json.get("savedAt").getAsLong();
            if (age >= 0 && age < MAX_AGE && json.get("version").getAsLong() == VodConfig.get().getConfig().getTime()) {
                for (JsonElement element : json.getAsJsonArray("sources")) {
                    JsonObject choice = element.getAsJsonObject();
                    add(items, title, choice.get("key").getAsString(), choice.get("id").getAsString(), choice.get("name").getAsString());
                }
            }
        } catch (RuntimeException stale) {
            // Older arrays have no subscription version or expiry. Treat them as a cache miss.
            preferences().edit().remove(entry).apply();
        }
        if (choices != null && choices.size() > 1) save(cid, name, items);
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
        JsonObject json = new JsonObject();
        json.addProperty("savedAt", System.currentTimeMillis());
        json.addProperty("version", VodConfig.get().getConfig().getTime());
        json.add("sources", choices);
        preferences().edit().putString(key(cid, name), json.toString()).apply();
    }
}
