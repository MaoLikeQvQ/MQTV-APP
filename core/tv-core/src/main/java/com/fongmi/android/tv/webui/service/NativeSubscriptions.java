package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.config.feed.PluginConsent;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.tv.core.SubscriptionAddress;
import com.google.gson.JsonParser;

import org.json.JSONArray;
import org.json.JSONObject;

/** The bridge returns IDs and labels only. Changing an address requires a new user-supplied URL. */
final class NativeSubscriptions {
    private NativeSubscriptions() {}

    static JSONObject configuration() throws Exception {
        Config config = Config.vod();
        JSONArray sites = new JSONArray();
        if (!config.isEmpty() && config.getId() == VodConfig.getCid()) {
            for (Site site : VodConfig.get().getSites())
                sites.put(new JSONObject().put("key", site.getKey()).put("name", site.getName()));
        }
        JSONObject result = new JSONObject().put("id", config.getId()).put("configured", !config.isEmpty())
                .put("name", config.isEmpty() ? "" : SubscriptionAddress.displayName(config.getName(), config.getUrl()))
                .put("currentHomeKey", VodConfig.get().getHome().getKey()).put("sites", sites)
                .put("revision", VodSubscriptions.revision());
        PluginConsent consent = VodConfig.get().pluginConsent();
        if (consent != null && !config.isEmpty() && config.getId() == VodConfig.getCid()) {
            var manifest = consent.manifest();
            result.put("pluginTrust", new JSONObject().put("state", consent.state())
                    .put("digest", manifest.digest()).put("count", manifest.count())
                    .put("sources", new JSONArray(manifest.sources())).put("kinds", new JSONArray(manifest.kinds())));
        }
        return result;
    }

    static JSONObject list() throws Exception {
        int active = Config.vod().getId();
        JSONArray items = new JSONArray();
        for (Config record : Config.getAll(0)) {
            if (record.isEmpty()) continue;
            int count = 0;
            try {
                var snapshot = JsonParser.parseString(record.snapshot()).getAsJsonObject();
                count = snapshot.getAsJsonArray("sites").size();
            } catch (RuntimeException ignored) {
                // Legacy or failed subscriptions remain editable even without a snapshot.
            }
            int id = record.getId();
            items.put(new JSONObject().put("id", id).put("active", active == id)
                    .put("name", SubscriptionAddress.displayName(record.getName(), record.getUrl()))
                    .put("siteCount", count).put("lastUpdated", ResourceUpdates.lastUpdated(id))
                    .put("lastResult", ResourceUpdates.lastResult(id)));
        }
        return new JSONObject().put("items", items).put("config", configuration());
    }

    static void change(String action, JSONObject params) throws Exception {
        boolean add = "subscription.add".equals(action) || "config.set".equals(action);
        int id = add ? 0 : NativeAppInput.integer(params.opt("id"), "id", 1, Integer.MAX_VALUE);
        switch (action) {
            case "subscription.add", "config.set", "subscription.edit" -> {
                String name = params.has("name") ? NativeAppInput.editableText(params.opt("name"), "name", 100, false) : "";
                String url = id > 0 && !params.has("url") ? VodSubscriptions.require(id).getUrl()
                        : NativeAppInput.text(params.opt("url"), "url", 4096);
                VodSubscriptions.save(id, url, name);
            }
            case "subscription.activate" -> VodSubscriptions.activate(id);
            case "subscription.trust" -> PluginConsent.decide(id,
                    NativeAppInput.text(params.opt("digest"), "digest", 64), NativeAppInput.bool(params.opt("allow"), "allow"));
            case "subscription.refresh" -> VodSubscriptions.refresh(id);
            case "subscription.remove" -> VodSubscriptions.remove(id);
            default -> throw new IllegalArgumentException("不支持的订阅操作");
        }
    }
}
