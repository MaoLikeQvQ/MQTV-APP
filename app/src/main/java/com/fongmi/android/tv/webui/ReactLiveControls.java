package com.fongmi.android.tv.webui;

import android.app.Activity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.EpgData;
import com.fongmi.android.tv.player.PlayerManager;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.time.ZoneId;

/** Live playback retains its existing controller, EPG and source/headers pipeline. */
public final class ReactLiveControls {
    public interface Host {
        PlayerManager player();
        Channel channel();
        List<Group> groups();
        ZoneId zoneId();
        void select(Group group, Channel channel);
        void line(int index);
        void program(EpgData program);
        void previous();
        void next();
        void ready();
        void unavailable();
    }
    private final Activity activity;
    private final Host host;
    private NativePlayerControls controls;
    private boolean closed;
    private String error = "", options = "";
    private long revision;
    public ReactLiveControls(Activity activity, FrameLayout video, Host host) {
        this.activity = activity; this.host = host;
        NativePlayerControls.prepare(activity, () -> {
            if (closed || activity.isFinishing() || activity.isDestroyed()) return;
            controls = NativePlayerControls.attach(activity, video, new NativePlayerControls.Host() {
                public JSONObject state() throws JSONException { return snapshot(); }
                public void command(JSONObject command) throws JSONException { execute(command); }
                public void ready() { host.ready(); }
                public void unavailable() { host.unavailable(); }
            });
            if (controls != null) controls.start();
        });
    }
    private String channelId(int group, int channel, Channel value) { return "channel:" + group + ":" + channel + ":" + com.github.catvod.utils.Util.base64(value.getNumber() + value.getName()); }
    public JSONObject snapshot() throws JSONException {
        Channel current = host.channel();
        JSONArray channels = new JSONArray(), lines = new JSONArray(), programs = new JSONArray();
        List<Group> groups = host.groups();
        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            if (group.isHidden()) continue;
            for (int c = 0; c < group.getChannel().size(); c++) {
                Channel item = group.getChannel().get(c);
                channels.put(new JSONObject().put("id", channelId(g, c, item)).put("name", group.getName() + " · " + item.getName())
                        .put("selected", current == item));
            }
        }
        if (current != null) {
            for (int i = 0; i < current.getUrls().size(); i++) lines.put(new JSONObject().put("id", "line:" + i)
                    .put("name", "线路 " + (i + 1)).put("selected", current.getIndex() == i).put("enabled", true));
            List<EpgData> items = current.getData(host.zoneId()).getList();
            for (int i = 0; i < items.size(); i++) {
                EpgData item = items.get(i);
                programs.put(new JSONObject().put("id", "program:" + i + ":" + item.getStartTime())
                        .put("name", item.format()).put("selected", item.isSelected()).put("enabled", !item.isFuture()));
            }
        }
        String signature = channels.toString() + lines;
        if (!signature.equals(options)) { options = signature; revision++; }
        PlayerManager player = host.player();
        return new JSONObject().put("revision", revision).put("isLive", true).put("title", current == null ? "直播" : current.getName())
                .put("episodeTitle", "").put("playing", player != null && player.isPlaying()).put("playWhenReady", player != null && player.isPlaying())
                .put("positionMs", player == null ? 0 : Math.max(0, player.getPosition())).put("durationMs", player == null ? 0 : Math.max(0, player.getDuration()))
                .put("speed", player == null ? 1 : player.getSpeed()).put("fullscreen", true).put("buffering", buffering).put("error", error)
                .put("canSeek", false).put("canPrevious", current != null).put("canNext", current != null)
                .put("sources", lines).put("episodes", channels).put("livePrograms", programs);
    }
    private boolean buffering;
    public void buffering(boolean value) { buffering = value; if (!value) error = ""; }
    public void error(String message) { error = message == null ? "直播播放失败" : message; }
    private void execute(JSONObject command) throws JSONException {
        PlayerManager player = host.player();
        if (player == null) return;
        switch (command.getString("action")) {
            case "play" -> player.play();
            case "pause" -> player.pause();
            case "next" -> host.next();
            case "previous" -> host.previous();
            case "exitFullscreen" -> activity.finish();
            case "speed" -> { float value = (float) command.getDouble("value"); if (Float.isFinite(value) && value >= .25f && value <= 3) player.setSpeed(value); }
            case "episode", "source" -> {
                snapshot();
                if (command.getLong("revision") != revision) return;
                String identity = command.getString("id");
                if (command.getString("action").equals("source") && host.channel() != null) {
                    for (int i = 0; i < host.channel().getUrls().size(); i++) if (identity.equals("line:" + i)) { host.line(i); return; }
                } else {
                    List<Group> groups = host.groups();
                    for (int g = 0; g < groups.size(); g++) {
                        Group group = groups.get(g);
                        if (group.isHidden()) continue;
                        for (int c = 0; c < group.getChannel().size(); c++) if (identity.equals(channelId(g, c, group.getChannel().get(c)))) { host.select(group, group.getChannel().get(c)); return; }
                    }
                }
            }
            case "liveProgram" -> {
                Channel current = host.channel();
                if (current == null) return;
                String identity = command.getString("id");
                List<EpgData> items = current.getData(host.zoneId()).getList();
                for (int i = 0; i < items.size(); i++) if (identity.equals("program:" + i + ":" + items.get(i).getStartTime()) && !items.get(i).isFuture()) { host.program(items.get(i)); return; }
            }
        }
    }
    public boolean dispatchKeyEvent(KeyEvent event) { return controls != null && controls.active() && controls.dispatchKeyEvent(event); }
    public boolean active() { return controls != null && controls.active(); }
    public boolean back() { return controls != null && controls.closePanel(); }
    public void start() { if (controls != null) controls.start(); }
    public void stop() { if (controls != null) controls.stop(); }
    public void close() { closed = true; if (controls != null) controls.close(); }
}
