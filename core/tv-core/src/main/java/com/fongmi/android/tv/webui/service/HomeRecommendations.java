package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.bean.Vod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Only the recommendation page uses these groups. Category IDs are local to the actual provider. */
final class HomeRecommendations {
    enum Kind {
        MOVIE("热门电影", "电影|電影", "(?:动作|動作|喜剧|喜劇|爱情|愛情|科幻|恐怖|剧情|劇情|战争|戰爭|悬疑|懸疑|犯罪|惊悚|驚悚|奇幻|冒险|冒險|灾难|災難|武侠|武俠)片"),
        SERIES("热播剧集", "电视剧|電視劇|连续剧|連續劇|剧集|劇集|影集", "(?:国产|國產|内地|內地|大陆|大陸|香港|港|台湾|台灣|臺灣|台|臺|港澳|港台|日韩|日韓|日|韩|韓|泰|马泰|馬泰|亚洲|亞洲|欧美|歐美|美|英|海外|其他)[剧劇]"),
        ANIME("热门动漫", "动漫|動漫|动画|動畫|番剧|番劇|国漫|國漫|日漫", "アニメ|动漫电影|動畫電影");

        final String title;
        final Pattern main;
        final Pattern matches;

        Kind(String title, String main, String genres) {
            this.title = title;
            this.main = Pattern.compile(main);
            this.matches = Pattern.compile(main + "|" + genres);
        }
    }

    private static final Pattern EXCLUDED = Pattern.compile(
            "体育|體育|赛事|賽事|足球|篮球|籃球|台球|网球|網球|电竞|電競|综艺|綜藝|纪录|紀錄|记录片|記錄片|解说|解說|预告|預告|花絮|短剧|短劇|漫剧|漫劇|写真|寫真|成人片|成人电影|成人電影|情色|A片");
    private static final Pattern EVENT = Pattern.compile(
            "常规赛|常規賽|季后赛|季後賽|联赛|聯賽|[赛賽]季|[预預]告片|[电電]影解[说說]|影视解说|影視解說");
    private final Map<String, String> types;
    private final Map<Kind, ArrayDeque<Vod>> groups = new EnumMap<>(Kind.class);
    private final Set<String> ids = new HashSet<>();

    HomeRecommendations(Map<String, String> types) {
        this.types = types;
        for (Kind kind : Kind.values()) groups.put(kind, new ArrayDeque<>());
    }

    private static boolean excluded(String text) {
        return SourcePolicy.blockedSearchCategory(text) || EXCLUDED.matcher(text).find();
    }

    private static Kind kind(String name) {
        if (Kind.ANIME.matches.matcher(name).find()) return Kind.ANIME;
        if (Kind.SERIES.matches.matcher(name).find()) return Kind.SERIES;
        return Kind.MOVIE.matches.matcher(name).find() ? Kind.MOVIE : null;
    }

    List<String> categories(Kind target, Map<String, String> parents) {
        if (groups.get(target).size() >= 14) return List.of();
        String primary = null;
        List<String> alternatives = new ArrayList<>();
        for (var type : types.entrySet()) {
            String name = type.getValue();
            if (excluded(name) || kind(name) != target) continue;
            if (primary == null && target.main.matcher(name).matches()) primary = type.getKey();
            else alternatives.add(type.getKey());
        }
        // Some CMS parents only contain videos assigned directly to the parent.
        if (primary == null) return alternatives.stream().limit(2).toList();
        for (String id : alternatives) {
            if (primary.equals(parents.get(id))) return List.of(primary, id);
        }
        return alternatives.isEmpty() ? List.of(primary) : List.of(primary, alternatives.get(0));
    }

    void add(List<Vod> videos, Kind fromCategory) {
        for (Vod video : videos) {
            String labels = String.join(" ", video.getTypeName(), types.getOrDefault(video.getTypeId(), ""),
                    types.getOrDefault(video.getParentTypeId(), ""), video.getVodClass());
            if (excluded(labels) || excluded(video.getRemarks()) || EVENT.matcher(video.getName()).find()) continue;
            Kind group = kind(labels);
            if (group == null) group = fromCategory;
            if (group == null || video.getId().isBlank() || video.getName().isBlank() || !ids.add(video.getId())) continue;
            groups.get(group).add(video);
        }
    }

    List<Vod> featured() {
        List<Vod> result = new ArrayList<>();
        // One hero and up to two five-column TV rows, in provider order within each group.
        while (result.size() < 11) {
            int before = result.size();
            for (var group : groups.values()) {
                if (!group.isEmpty()) result.add(group.removeFirst());
                if (result.size() == 11) break;
            }
            if (before == result.size()) break;
        }
        return result;
    }

    List<Vod> remaining(Kind kind) {
        return groups.get(kind).stream().limit(10).toList();
    }
}
