package com.fongmi.android.tv.webui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import androidx.webkit.WebViewFeature;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewOutcomeReceiver;
import androidx.webkit.WebViewStartUpConfig;
import androidx.webkit.WebViewStartUpResult;
import androidx.webkit.WebViewStartupException;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Local UI only: playback, source URLs, headers and persistence remain in the native host. */
public final class NativePlayerControls {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String PLAYER_PAGE = ORIGIN + "/webui/index.html?nativePlayer=1";
    private final String page;
    private static final Executor STARTUP_EXECUTOR = Executors.newSingleThreadExecutor();
    public interface Host {
        JSONObject state() throws JSONException;
        void command(JSONObject command) throws JSONException;
        void ready();
        void unavailable();
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WebView view;
    private final Host host;
    private boolean ready, closed, running, panel;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            publish();
            if (running && !closed) handler.postDelayed(this, 500);
        }
    };

    public static void prepare(Activity activity, Runnable onReady) {
        // Avoid initializing WebView at all in builds that do not contain the local UI.
        try (var ignored = activity.getAssets().open("webui/index.html")) {
            WebViewStartUpConfig config = new WebViewStartUpConfig.Builder(STARTUP_EXECUTOR).build();
            WebViewCompat.startUpWebView(activity.getApplicationContext(), config,
                    new WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException>() {
                        @Override public void onResult(@NonNull WebViewStartUpResult result) { onReady.run(); }
                        @Override public void onError(@NonNull WebViewStartupException error) {
                            Log.w("NativePlayerControls", "WebView startup failed", error);
                            if (activity.getIntent().getBooleanExtra("reactPlayback", false)) {
                                com.fongmi.android.tv.utils.Notify.show("播放界面启动失败，请更新系统 WebView 后重试");
                                activity.finish();
                            }
                        }
                    });
        } catch (IOException absent) {
            if (activity.getIntent().getBooleanExtra("reactPlayback", false)) {
                com.fongmi.android.tv.utils.Notify.show("安装包缺少播放界面，请重新安装正式版本");
                activity.finish();
            }
        }
    }

    public static NativePlayerControls attach(Activity activity, FrameLayout parent, Host host) {
        // The current integration package includes the Web bundle explicitly. Standard
        // builds without it retain the existing native controller.
        try (var ignored = activity.getAssets().open("webui/index.html")) {
            return new NativePlayerControls(activity, parent, host, PLAYER_PAGE);
        } catch (IOException | RuntimeException failure) {
            host.unavailable();
            return null;
        }
    }

    public static NativePlayerControls attachDetail(Activity activity, FrameLayout parent, Host host) {
        try { return new NativePlayerControls(activity, parent, host, ORIGIN + "/webui/index.html?nativeDetail=1"); }
        catch (RuntimeException error) { host.unavailable(); return null; }
    }
    @SuppressLint("SetJavaScriptEnabled")
    private NativePlayerControls(Activity activity, FrameLayout parent, Host host, String page) {
        this.page = page;
        this.host = host;
        view = new WebView(activity);
        view.setTag("native-player-controls");
        view.setContentDescription("原生播放器 React 控件");
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setVisibility(View.INVISIBLE);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setDomStorageEnabled(false);
        view.getSettings().setSupportMultipleWindows(false);
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            view.destroy();
            throw new IllegalStateException("系统 WebView 不支持安全播放器通信");
        }
        Commands commands = new Commands();
        WebViewCompat.addWebMessageListener(view, "NativePlayer", java.util.Set.of(ORIGIN),
                (web, message, sourceOrigin, isMainFrame, reply) -> {
                    if (isMainFrame && ORIGIN.equals(sourceOrigin.toString()) && page.equals(web.getUrl()))
                        commands.postMessage(message.getData());
                });
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if (!"https".equals(uri.getScheme()) || !"appassets.androidplatform.net".equals(uri.getHost())
                        || uri.getPort() != -1 || uri.getUserInfo() != null || !"GET".equals(request.getMethod())
                        || !NativePagePolicy.isLocal(uri.toString())) return blocked();
                String mime = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "text/javascript"
                        : path.endsWith(".css") ? "text/css" : path.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream";
                try {
                    return new WebResourceResponse(mime, "UTF-8", 200, "OK", Map.of(
                            "Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-src 'none'; connect-src 'none'; base-uri 'none'"),
                            activity.getAssets().open(path.substring(1)));
                } catch (IOException missing) { return blocked(); }
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) fail("Local player UI could not load");
            }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
                fail("Player UI renderer stopped");
                return true;
            }
        });
        parent.addView(view, new FrameLayout.LayoutParams(-1, -1));
        view.loadUrl(page);
        handler.postDelayed(() -> { if (!ready && !closed) fail("Player UI did not become ready"); }, 15000);
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", Map.of(), new ByteArrayInputStream(new byte[0]));
    }
    private final class Commands {
        public void postMessage(String json) {
            if (json == null || json.length() > 4096) return;
            handler.post(() -> {
                if (closed || !page.equals(view.getUrl())) return;
                try {
                    JSONObject command = new JSONObject(json);
                    String action = command.getString("action");
                    if ("ready".equals(action)) {
                        ready = true;
                        view.setVisibility(View.VISIBLE);
                        host.ready();
                    } else if (!ready) return;
                    else if ("panel".equals(action)) panel = command.getBoolean("open");
                    else host.command(command);
                    publish();
                } catch (JSONException | IllegalArgumentException invalid) {
                    Log.w("NativePlayerControls", "Rejected malformed player command");
                }
            });
        }
    }
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (!active()) return false;
        showControls();
        view.requestFocus();
        return view.dispatchKeyEvent(event);
    }
    public boolean active() { return ready && !closed; }
    public boolean closePanel() {
        if (!active() || !panel) return false;
        panel = false;
        view.evaluateJavascript("window.dispatchEvent(new Event('native-player-back'))", null);
        return true;
    }
    public void publish() {
        if (!active()) return;
        try {
            view.evaluateJavascript("window.dispatchEvent(new CustomEvent('native-player-state',{detail:"
                    + host.state() + "}))", null);
        } catch (JSONException error) { Log.w("NativePlayerControls", "Cannot serialize player state", error); }
    }
    public void start() {
        if (closed) return;
        view.onResume();
        if (running) return;
        running = true;
        handler.post(ticker);
    }
    public void stop() {
        running = false;
        handler.removeCallbacks(ticker);
        view.onPause();
    }
    public void setVisible(boolean visible) { if (active()) view.setVisibility(visible ? View.VISIBLE : View.GONE); }
    public void showControls() {
        if (active()) view.evaluateJavascript("window.dispatchEvent(new Event('native-player-show'))", null);
    }
    public void hideControls() {
        if (active()) view.evaluateJavascript("window.dispatchEvent(new Event('native-player-hide'))", null);
    }
    private void fail(String reason) {
        Log.w("NativePlayerControls", reason);
        close();
        host.unavailable();
    }
    public void close() {
        if (closed) return;
        closed = true;
        ready = false;
        handler.removeCallbacksAndMessages(null);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
            WebViewCompat.removeWebMessageListener(view, "NativePlayer");
        view.stopLoading();
        if (view.getParent() instanceof ViewGroup parent) parent.removeView(view);
        view.destroy();
    }
}
