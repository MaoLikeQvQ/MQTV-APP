package com.fongmi.android.tv.probe;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fongmi.android.tv.webui.environment.DeviceEnvironment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLConnection;

/** Isolated M0 layer test. Not a replacement for VideoActivity or the app's playback engine. */
public final class WebUiProbeActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private FrameLayout root;
    private LinearLayout content;
    private FrameLayout video;
    private PlayerView playerView;
    private ImageButton fullscreenButton;
    private WebView webView;
    private ExoPlayer player;
    private DeviceEnvironment environment;
    private boolean fullscreen;
    private boolean pageReady;
    private boolean previewOnly;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        previewOnly = getIntent().getBooleanExtra("previewOnly", false);
        environment = new DeviceEnvironment(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            int left = fullscreen ? 0 : bars.left, top = fullscreen ? 0 : bars.top;
            int right = fullscreen ? 0 : bars.right, bottom = fullscreen ? 0 : bars.bottom;
            boolean changed = view.getPaddingLeft() != left || view.getPaddingTop() != top
                    || view.getPaddingRight() != right || view.getPaddingBottom() != bottom;
            view.setPadding(left, top, right, bottom);
            if (changed && !fullscreen) view.post(() -> { if (!isFinishing() && !isDestroyed()) layoutContent(); });
            return insets;
        });
        video = new FrameLayout(this);
        video.setBackgroundColor(Color.BLACK);
        playerView = new PlayerView(this);
        playerView.setKeepScreenOn(true);
        playerView.setControllerAutoShow(true);
        video.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
        fullscreenButton = new ImageButton(this);
        fullscreenButton.setImageResource(android.R.drawable.ic_menu_crop);
        fullscreenButton.setContentDescription("全屏");
        fullscreenButton.setBackgroundColor(0x66000000);
        FrameLayout.LayoutParams button = new FrameLayout.LayoutParams(dp(48), dp(48), android.view.Gravity.TOP | android.view.Gravity.END);
        video.addView(fullscreenButton, button);
        fullscreenButton.setOnClickListener(view -> setFullscreen(!fullscreen));
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        String media = getIntent().getStringExtra("mediaUri");
        if (media != null) {
            player.setMediaItem(MediaItem.fromUri(media));
            player.prepare();
            player.play();
        }
        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setAllowFileAccess(false);
        webView.getSettings().setAllowContentAccess(false);
        webView.getSettings().setDomStorageEnabled(false);
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true; // no external navigation or JavaScript bridge in M0
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if (!(ORIGIN.equals(uri.getScheme() + "://" + uri.getHost())) || uri.getPort() != -1
                        || path == null || !path.startsWith("/webui/") || path.contains("..")
                        || !"GET".equals(request.getMethod())) return blocked();
                try {
                    String mime = path.endsWith(".js") ? "text/javascript" : URLConnection.guessContentTypeFromName(path);
                    return new WebResourceResponse(mime == null ? "application/octet-stream" : mime,
                            "UTF-8", getAssets().open(path.substring(1)));
                } catch (IOException error) { return blocked(); }
            }
            @Override public void onPageFinished(WebView view, String url) { pageReady = true; }
        });
        // This is an explicit fixture profile, not production native->React environment transport.
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        webView.loadUrl(ORIGIN + "/webui/index.html?" + (previewOnly ? "" : "embedded=1&") + "device=" + (tablet ? "tablet" : "phone"));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!fullscreen && (r - l != or - ol || b - t != ob - ot)) layoutContent();
        });
        layoutContent();
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void detach(View view) {
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
    }
    private void layoutContent() {
        detach(video); detach(webView);
        root.removeAllViews();
        if (previewOnly) {
            root.addView(webView, new FrameLayout.LayoutParams(-1, -1));
            return;
        }
        content = new LinearLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        int availableWidth = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
        int availableHeight = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
        boolean wide = availableWidth >= dp(840) && availableHeight >= dp(480)
                && getResources().getConfiguration().smallestScreenWidthDp >= 600;
        content.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int width = availableWidth > 0 ? availableWidth : getResources().getDisplayMetrics().widthPixels;
        int videoWidth = wide ? Math.round(width * .56f) : width;
        content.addView(video, new LinearLayout.LayoutParams(videoWidth, Math.round(videoWidth * 9f / 16f)));
        content.addView(webView, wide ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));
    }
    public void setFullscreen(boolean value) {
        fullscreen = value;
        WindowInsetsControllerCompat bars = new WindowInsetsControllerCompat(getWindow(), root);
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (value) bars.hide(WindowInsetsCompat.Type.systemBars());
        else bars.show(WindowInsetsCompat.Type.systemBars());
        ViewCompat.requestApplyInsets(root);
        detach(video); detach(webView);
        root.removeAllViews();
        if (value) root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        else layoutContent();
        playerView.showController();
    }
    @Override public void onBackPressed() { if (fullscreen) setFullscreen(false); else super.onBackPressed(); }
    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (!fullscreen) root.post(this::layoutContent);
    }
    public ExoPlayer player() { return player; }
    public PlayerView playerView() { return playerView; }
    public View video() { return video; }
    public WebView webView() { return webView; }
    public boolean isFullscreen() { return fullscreen; }
    public boolean isPageReady() { return pageReady; }
    public DeviceEnvironment environment() { return environment; }
    @Override protected void onPause() { super.onPause(); player.pause(); webView.onPause(); }
    @Override protected void onResume() { super.onResume(); if (webView != null) webView.onResume(); }
    @Override protected void onDestroy() {
        playerView.setPlayer(null);
        player.release();
        detach(webView); webView.destroy();
        super.onDestroy();
    }
}
