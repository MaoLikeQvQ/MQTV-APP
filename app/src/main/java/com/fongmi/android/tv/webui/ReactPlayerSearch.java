package com.fongmi.android.tv.webui;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.SubtitleApi;
import com.fongmi.android.tv.api.DanmakuApi;
import com.fongmi.android.tv.bean.SubtitleSearchItem;
import com.fongmi.android.tv.bean.Danmaku;
import com.fongmi.android.tv.player.PlayerManager;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.List;
import java.util.function.Supplier;

/** Native search/download retains resource URLs and credentials outside JavaScript. */
public final class ReactPlayerSearch {
    private final Supplier<PlayerManager> player;
    private List<SubtitleSearchItem> subtitles = List.of();
    private List<Danmaku> danmakus = List.of();
    private String kind = "", status = "";
    private long generation, revision;
    private boolean closed;
    public ReactPlayerSearch(Supplier<PlayerManager> player) { this.player = player; }
    public JSONObject snapshot() throws JSONException {
        JSONArray items = new JSONArray();
        if (kind.equals("subtitle")) for (int i = 0; i < subtitles.size(); i++) items.put(new JSONObject().put("id", revision + ":" + i).put("name", subtitles.get(i).getText()));
        if (kind.equals("danmaku")) for (int i = 0; i < danmakus.size(); i++) items.put(new JSONObject().put("id", revision + ":" + i).put("name", danmakus.get(i).getName()));
        return new JSONObject().put("kind", kind).put("status", status).put("items", items);
    }
    private void error(long request, Exception error) { App.post(() -> { if (!closed && generation == request) status = "操作失败：" + error.getMessage(); }); }
    public void search(String type, String keyword) {
        keyword = keyword.trim();
        if (keyword.isEmpty() || keyword.length() > 200) throw new IllegalArgumentException("请输入有效搜索词");
        long request = ++generation;
        revision++;
        subtitles = List.of(); danmakus = List.of(); kind = type; status = "正在搜索";
        if (type.equals("subtitle")) {
            if (!SubtitleApi.hasToken()) { status = "字幕搜索未配置，请先配置字幕服务"; return; }
            SubtitleApi.search(keyword, 0, page -> App.post(() -> {
                if (closed || request != generation) return;
                subtitles = page.getItems(); revision++; status = subtitles.isEmpty() ? "没有搜索结果" : "请选择字幕";
            }), e -> error(request, e));
        } else {
            if (!DanmakuApi.canSearch()) { status = "弹幕搜索未配置，请先配置弹幕服务"; return; }
            DanmakuApi.search(keyword, "", items -> App.post(() -> {
                if (closed || request != generation) return;
                danmakus = items; revision++; status = items.isEmpty() ? "没有搜索结果" : "请选择弹幕";
            }), e -> error(request, e));
        }
    }
    private void showSubtitles(long request, List<SubtitleSearchItem> items) {
        App.post(() -> { if (!closed && request == generation) { subtitles = items; revision++; status = items.isEmpty() ? "没有可用字幕" : "请选择字幕文件"; } });
    }
    public void select(String identity) {
        int index;
        if (!identity.startsWith(revision + ":")) throw new IllegalArgumentException("搜索结果已改变");
        try { index = Integer.parseInt(identity.substring(identity.indexOf(':') + 1)); } catch (NumberFormatException e) { return; }
        if (index < 0 || player.get() == null) return;
        long request = generation;
        if (kind.equals("danmaku") && index < danmakus.size()) {
            player.get().setDanmaku(danmakus.get(index)); status = "弹幕已加载";
        } else if (kind.equals("subtitle") && index < subtitles.size()) {
            SubtitleSearchItem item = subtitles.get(index);
            status = "正在加载字幕";
            if (!item.hasUrl()) SubtitleApi.detail(item.getId(), items -> showSubtitles(request, items), e -> error(request, e));
            else if (item.isRemote()) SubtitleApi.loadSubtitle(item, items -> {
                if (items.size() == 1 && !items.get(0).isRemote()) applySubtitle(request, items.get(0));
                else showSubtitles(request, items);
            }, e -> error(request, e));
            else applySubtitle(request, item);
        }
    }
    private void applySubtitle(long request, SubtitleSearchItem item) {
        App.post(() -> { if (!closed && generation == request && player.get() != null) { player.get().setSub(item.toSub()); status = "字幕已加载"; } });
    }
    public void close() { closed = true; generation++; }
}
