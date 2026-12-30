package com.fongmi.android.tv.webui;

import android.content.Intent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import com.facebook.react.uimanager.util.ReactFindViewUtil;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.QuickAdapter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/** The React detail page owns navigation. Its cover reserves the native video's bounds. */
public abstract class NativePlaybackHost extends VideoActivity {
    private final ViewTreeObserver.OnPreDrawListener layoutPlayer = this::positionPlayer;
    private final int[] origin = new int[2], location = new int[2];
    private FrameLayout container;
    private View anchor, stage;
    private String slot;

    abstract void event(String type, JSONObject payload);

    @Override protected boolean deferredContent() { return true; }
    @Override protected boolean customWall() { return false; }

    boolean openInline(FrameLayout root, Intent request) {
        String target = request.getStringExtra("inlineSlot");
        if (target == null || target.isEmpty()) return false;
        View cover = ReactFindViewUtil.findView(root, target);
        if (cover == null) throw new IllegalStateException("详情页已关闭");
        closeInline();
        slot = target;
        anchor = cover;
        container = root;
        try {
            stage = createInlinePlayer(request);
            root.addView(stage, new FrameLayout.LayoutParams(cover.getWidth(), cover.getHeight()));
            root.getViewTreeObserver().addOnPreDrawListener(layoutPlayer);
            return true;
        } catch (RuntimeException error) {
            closeInline();
            throw error;
        }
    }

    // Keep the same SurfaceView attached across rotation, changes to insets and fullscreen.
    private boolean positionPlayer() {
        if (stage == null) return true;
        boolean full = inlineFullscreen();
        if (!full && (anchor == null || !anchor.isAttachedToWindow()))
            anchor = ReactFindViewUtil.findView(container, slot);
        if (!full && anchor == null) {
            stage.setVisibility(View.INVISIBLE);
            return true;
        }
        stage.setVisibility(View.VISIBLE);
        container.getLocationInWindow(origin);
        if (!full) anchor.getLocationInWindow(location);
        stage.setTranslationX(full ? 0 : location[0] - origin[0] - container.getPaddingLeft());
        stage.setTranslationY(full ? 0 : location[1] - origin[1] - container.getPaddingTop());
        int width = full ? -1 : anchor.getWidth();
        int height = full ? -1 : anchor.getHeight();
        var params = stage.getLayoutParams();
        if (params.width == width && params.height == height) return true;
        params.width = width;
        params.height = height;
        stage.setLayoutParams(params);
        return false;
    }

    boolean inlineFullscreen() { return slot != null && (isFullscreenForPlayback() || isInPictureInPictureMode()); }
    boolean handleInlineBack() { return slot != null && handlePlayerBack(); }

    boolean inlineAction(String action, JSONObject args) {
        if (slot == null || !slot.equals(args.optString("slot"))) return false;
        if ("playback.close".equals(action)) closeInline();
        else selectPlayback(args);
        return true;
    }

    @Override protected void finishPlayback() {
        if (slot != null) event("playback.exit", new JSONObject());
    }

    @Override protected void emitPlayerState(List<QuickAdapter.Route> routes, String key, String id, String flag, Episode episode, boolean favorite) {
        if (slot == null) return;
        try {
            JSONArray choices = new JSONArray();
            for (QuickAdapter.Route route : routes) {
                var source = route.source();
                choices.put(new JSONObject().put("siteKey", source.getSiteKey()).put("vodId", source.getId())
                        .put("site", source.getSiteName()).put("line", route.line()).put("status", route.status())
                        .put("flag", route.flag() == null ? "" : route.flag().getFlag()));
            }
            JSONObject state = new JSONObject().put("slot", slot).put("routes", choices)
                    .put("siteKey", key).put("vodId", id).put("flag", flag).put("favorite", favorite);
            if (episode != null) state.put("episodeId", episode.stableId(key, id, flag)).put("episodeName", episode.getName());
            event("playback.state", state);
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    void closeInline() {
        if (slot == null) return;
        container.getViewTreeObserver().removeOnPreDrawListener(layoutPlayer);
        slot = null;
        disposeVod();
        if (stage != null) container.removeView(stage);
        stage = anchor = null;
        container = null;
    }
}
