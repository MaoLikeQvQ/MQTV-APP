package com.fongmi.android.tv.bean;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** DTO boundary for the scanner event, preserving actual JSON episode names and IDs. */
public final class Result {
    private final List<Vod> list = new ArrayList<>();
    public static Result empty() { return new Result(); }
    public static Result fromJson(String body) {
        Result result = new Result();
        var items = new JSONObject(body).getJSONArray("list");
        for (int i = 0; i < items.length(); i++) result.list.add(new Vod(items.getJSONObject(i)));
        return result;
    }
    public List<Vod> getList() { return list; }
    public Vod getVod() { return list.get(0); }
    public static final class Vod {
        private final JSONObject value;
        private final List<Flag> flags = new ArrayList<>();
        private Vod(JSONObject value) { this.value = value; }
        public Vod setFlags() {
            flags.clear();
            String[] names = value.optString("vod_play_from").split("\\$\\$\\$", -1);
            String[] lines = value.optString("vod_play_url").split("\\$\\$\\$", -1);
            for (int i = 0; i < names.length && i < lines.length; i++) {
                List<Episode> episodes = new ArrayList<>();
                for (String item : lines[i].split("#")) {
                    String[] pair = item.split("\\$", 2);
                    if (pair.length == 2) episodes.add(new Episode(pair[0], pair[1]));
                }
                flags.add(new Flag(names[i], episodes));
            }
            return this;
        }
        public List<Flag> getFlags() { return flags; }
    }
    public record Flag(String getFlag, List<Episode> getEpisodes) { }
    public record Episode(String getName, String getUrl) { }
}
