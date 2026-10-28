package com.fongmi.android.tv.webui;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.playback.PlaybackAction;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ReactPlayerOptions {
    private ReactPlayerOptions() {}
    private static String id(String type, int index, String value) {
        return type + ":" + index + ":" + com.github.catvod.utils.Util.base64(value);
    }
    public static JSONObject snapshot(PlayerManager player) throws JSONException {
        JSONArray chapters = new JSONArray(), editions = new JSONArray(), parses = new JSONArray(), danmakus = new JSONArray();
        int i = 0;
        for (var chapter : player.getCurrentMediaChapters()) chapters.put(new JSONObject()
                .put("id", id("chapter", i++, chapter.label + chapter.timeUs)).put("name", chapter.label)
                .put("selected", chapter.selected).put("enabled", true));
        i = 0;
        for (var edition : player.getCurrentMediaEditions()) editions.put(new JSONObject()
                .put("id", id("edition", i++, edition.label + edition.durationUs)).put("name", edition.label)
                .put("selected", edition.selected).put("enabled", true));
        i = 0;
        for (Parse parse : VodConfig.get().getParses()) parses.put(new JSONObject()
                .put("id", id("parse", i++, parse.getName())).put("name", parse.getName())
                .put("selected", parse.isSelected()).put("enabled", true));
        i = 0;
        for (var item : player.getDanmakus()) danmakus.put(new JSONObject()
                .put("id", id("danmaku", i++, item.getName())).put("name", item.getName())
                .put("selected", item.isSelected()).put("enabled", true));
        return new JSONObject().put("danmakus", danmakus)
                .put("danmakuVisible", com.fongmi.android.tv.setting.DanmakuSetting.isShow())
                .put("chapters", chapters).put("editions", editions).put("parses", parses)
                .put("engine", PlaybackAction.getEngine(player));
    }
    public static void select(PlayerManager player, String action, String identity, java.util.function.Consumer<Parse> selectParse) {
        int i = 0;
        if (action.equals("chapter")) for (var item : player.getCurrentMediaChapters()) {
            if (id("chapter", i++, item.label + item.timeUs).equals(identity)) { player.selectChapter(item); return; }
        }
        if (action.equals("edition")) for (var item : player.getCurrentMediaEditions()) {
            if (id("edition", i++, item.label + item.durationUs).equals(identity)) { player.selectEdition(item); return; }
        }
        if (action.equals("danmaku")) for (var item : player.getDanmakus()) {
            if (id("danmaku", i++, item.getName()).equals(identity)) { player.toggleDanmaku(item); return; }
        }
        if (action.equals("parse")) for (Parse item : VodConfig.get().getParses()) {
            if (id("parse", i++, item.getName()).equals(identity)) { selectParse.accept(item); return; }
        }
        throw new IllegalArgumentException("选项已改变，请重新选择");
    }
}
