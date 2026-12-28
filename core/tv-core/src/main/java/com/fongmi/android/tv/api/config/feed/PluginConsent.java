package com.fongmi.android.tv.api.config.feed;

import android.content.Context;
import android.content.SharedPreferences;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.netdisk.WoggSpider;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.tv.core.feed.PluginManifest;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;

/** Local decisions are deliberately separate from the untrusted subscription and exported settings. */
public record PluginConsent(PluginManifest manifest, String state) {
    private static SharedPreferences store() {
        return App.get().getSharedPreferences("vod_plugin_consent", Context.MODE_PRIVATE);
    }

    public boolean allowed() {
        return "allowed".equals(state);
    }

    public static PluginConsent read(Config config, JsonObject snapshot) {
        PluginManifest manifest = PluginManifest.inspect(config.getUrl(), snapshot, WoggSpider::supports);
        String key = Integer.toString(config.getId());
        String saved = store().getString(key, "");
        if (manifest != null) {
            if (saved.equals("allow:" + manifest.digest())) return new PluginConsent(manifest, "allowed");
            if (saved.equals("deny:" + manifest.digest())) return new PluginConsent(manifest, "denied");
        }
        // A -> B -> A must not resurrect the original consent.
        if (!saved.isEmpty()) forget(config.getId());
        return manifest == null ? null : new PluginConsent(manifest, "pending");
    }

    public static void forget(int id) {
        if (!store().edit().remove(Integer.toString(id)).commit())
            throw new IllegalStateException("无法移除插件授权");
    }

    public static void decide(int id, String digest, boolean allow) throws Exception {
        synchronized (VodSubscriptions.class) {
            Config config = VodSubscriptions.require(id);
            PluginConsent current = VodConfig.get().pluginConsent();
            if (id != Config.vod().getId() || id != VodConfig.getCid() || current == null
                    || !current.manifest().digest().equals(digest))
                throw new IllegalArgumentException("订阅或插件已变化，请重新查看");
            // Check the persisted candidate too, before republishing anything from storage.
            JsonObject snapshot = JsonParser.parseString(config.snapshot()).getAsJsonObject();
            PluginManifest manifest = PluginManifest.inspect(config.getUrl(), snapshot, WoggSpider::supports);
            if (manifest == null || !manifest.digest().equals(digest))
                throw new IllegalArgumentException("插件已更新，请重新查看");
            String key = Integer.toString(id);
            String previous = store().getString(key, "");
            try {
                if (!store().edit().putString(key, (allow ? "allow:" : "deny:") + digest).commit())
                    throw new IOException("无法保存插件选择");
                VodSubscriptions.activate(id);
            } catch (Exception failure) {
                store().edit().putString(key, previous).apply();
                // Never keep a newly granted loader alive if its activation failed.
                VodSubscriptions.reset();
                VodSubscriptions.prepare();
                throw failure;
            }
        }
    }
}
