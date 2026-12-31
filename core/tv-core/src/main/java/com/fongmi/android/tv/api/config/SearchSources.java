package com.fongmi.android.tv.api.config;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Site;
import com.github.catvod.utils.Crypto;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** Home, history and search resolve through one validated subscription snapshot. */
public final class SearchSources {
    private SearchSources() {}

    public static List<Site> initialSites() {
        List<Site> sites = new ArrayList<>(VodConfig.get().getSites());
        sites.sort(java.util.Comparator.comparingInt(site -> site.getType() == 0 || site.getType() == 1 ? 0 : 1));
        return sites;
    }

    // Match the 6.0.3 on-disk key exactly, including the original child URL and site key.
    static String legacyKey(String url, String key) {
        return "search_" + Crypto.md5(url + "\u0000" + key);
    }

    public static VodConfig context(String key) {
        Site site = VodConfig.get().getSite(key);
        return VodConfig.get().contextFor(site.isEmpty() ? key : site.getKey());
    }

    public static String identity(Site site) {
        JsonObject fields = App.gson().toJsonTree(site).getAsJsonObject();
        for (String field : List.of("name", "searchable", "quickSearch", "changeable", "style", "hide", "indexs", "selected")) fields.remove(field);
        if (fields.has("header")) fields.add("header", App.gson().toJsonTree(new java.util.TreeMap<>(site.getHeader())));
        return VodConfig.getCid() + ":" + Crypto.md5(fields.toString());
    }

    public static List<com.fongmi.android.tv.bean.Rule> rules() { return VodConfig.get().getRules(); }
    public static List<String> ads() { return VodConfig.get().getAds(); }
}
