package com.fongmi.android.tv.webui;

import android.content.Intent;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import org.json.JSONObject;

/** Leanback uses its dedicated remote-controlled fullscreen player. */
public abstract class NativePlaybackHost extends AppCompatActivity {
    @Override protected void onStart() {
        super.onStart();
        NativePlatformLifecycle.restoreDisplayDensity(this);
    }

    abstract void event(String type, JSONObject payload);
    boolean openInline(FrameLayout root, Intent request) { return false; }
    boolean inlineAction(String action, JSONObject args) { return false; }
    boolean handleInlineBack() { return false; }
    boolean inlineFullscreen() { return false; }
    void refreshInlinePreference(String key) {}
    void closeInline() {}
}
