package com.fongmi.android.tv.search;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.setting.Setting;
import com.github.catvod.utils.Crypto;
import com.github.catvod.utils.Prefers;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Local network observations only, with no query/title information. Never disables a source. */
final class SourcePerformance {
    private static final String KEY = "mobile_search_performance_v1";
    private static final int MAX_SOURCES = 512;
    private static Map<String, SourceScore> scores;

    private SourcePerformance() {}

    private static void load() {
        if (scores != null) return;
        try {
            scores = App.gson().fromJson(Prefers.getString(KEY), new TypeToken<LinkedHashMap<String, SourceScore>>() {}.getType());
        } catch (Exception e) {
            android.util.Log.w("SourcePerformance", "Cannot read source performance", e);
        }
        if (scores == null) scores = new LinkedHashMap<>();
    }

    private static String identity(Site site) {
        return Crypto.md5(SearchSources.identity(site));
    }

    static synchronized void record(Site site, long elapsedMs, boolean success, int returned, int matched, Double relevance) {
        if (Setting.isIncognito()) return;
        com.fongmi.android.tv.quality.ResourceQualityReporter.search(site, success, elapsedMs, returned, matched, relevance);
        load();
        String key = identity(site);
        SourceScore score = scores.remove(key);
        if (score == null) score = new SourceScore();
        score.observe(elapsedMs, success, returned, matched);
        scores.put(key, score);
        while (scores.size() > MAX_SOURCES) scores.remove(scores.keySet().iterator().next());
        Prefers.put(KEY, App.gson().toJson(scores));
    }

    static synchronized List<Site> prioritize(List<Site> sites) {
        List<Site> ordered = new ArrayList<>(sites);
        if (Setting.isIncognito()) return ordered;
        load();
        // Stable sort keeps the resource pool order among unseen/equally rated sources.
        ordered.sort(Comparator.comparingDouble((Site site) -> {
            SourceScore score = scores.get(identity(site));
            return score == null ? new SourceScore().value() : score.value();
        }).reversed());
        return ordered;
    }
}
