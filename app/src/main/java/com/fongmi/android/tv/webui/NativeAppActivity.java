package com.fongmi.android.tv.webui;

import android.annotation.SuppressLint;
import android.app.SearchManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.model.GlideUrl;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.webui.environment.DeviceEnvironment;
import com.fongmi.android.tv.webui.service.NativeAppService;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.net.URLConnection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Local React application host, shared by phone, tablet and television builds. */
public final class NativeAppActivity extends AppCompatActivity {
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32));
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private NativeAppService service;
    private DeviceEnvironment environment;
    private WebView web;
    private volatile String navigation;
    private boolean ready;
    private volatile boolean closed;
    private volatile long generation;

    @Override protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        environment = new DeviceEnvironment(this);
        navigation = savedInstanceState == null ? null : savedInstanceState.getString("reactNavigation");
        service = new NativeAppService(this, this::event);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (ready) dispatch("native-app-back", new JSONObject());
                else finish();
            }
        });
        try { NativePlatformLifecycle.start(this); }
        catch (RuntimeException error) { android.util.Log.w("NativeApp", "Renderer startup failed", error); }
        loadPage();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void loadPage() {
        ready = false;
        generation++;
        if (web != null) { web.stopLoading(); web.destroy(); }
        try {
            // Failure is explicit: an old WebView must not silently enter the legacy application.
            var provider = WebViewCompat.getCurrentWebViewPackage(this);
            if (provider == null || Integer.parseInt(provider.versionName.split("\\.")[0]) < 109)
                throw new IllegalStateException("当前系统 WebView 版本过旧，请更新至 109 或更高版本后重试。");
            web = new WebView(this);
            web.setTag("native-react-app");
            web.setBackgroundColor(Color.rgb(252, 252, 251));
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowContentAccess(false);
            web.getSettings().setDomStorageEnabled(false);
            web.getSettings().setSupportMultipleWindows(false);
            web.getSettings().setMediaPlaybackRequiresUserGesture(true);
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
                throw new IllegalStateException("当前 WebView 不支持安全通信，请更新系统 WebView。");
            WebViewCompat.addWebMessageListener(web, "NativeApp", Set.of(NativePagePolicy.ORIGIN),
                    (view, message, sourceOrigin, isMainFrame, reply) -> {
                        if (!isMainFrame || !NativePagePolicy.ORIGIN.equals(sourceOrigin.toString())
                                || !NativePagePolicy.PAGE.equals(view.getUrl())) return;
                        receive(message.getData());
                    });
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                    ready = false;
                    long current = ++generation;
                    view.postDelayed(() -> {
                        if (active(current) && !ready) showFailure("应用初始化超时，请重试。");
                    }, 180000);
                }
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return true;
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    Uri uri = request.getUrl();
                    if (!"GET".equals(request.getMethod()) || !"https".equals(uri.getScheme())
                            || !"appassets.androidplatform.net".equals(uri.getHost()) || uri.getPort() != -1
                            || uri.getUserInfo() != null) return blocked();
                    String path = uri.getPath();
                    if (path != null && path.startsWith("/native-image/")) return image(path.substring(14));
                    if (!NativePagePolicy.isLocal(uri.toString())) return blocked();
                    try {
                        String mime = URLConnection.guessContentTypeFromName(path);
                        if (path.endsWith(".js")) mime = "text/javascript";
                        if (path.endsWith(".svg")) mime = "image/svg+xml";
                        return new WebResourceResponse(mime == null ? "application/octet-stream" : mime, "UTF-8", 200, "OK", Map.of(
                                "Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'"),
                                getAssets().open(path.substring(1)));
                    } catch (Exception missing) { return blocked(); }
                }
                @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                    if (request.isForMainFrame()) showFailure("应用页面加载失败，请重试。");
                }
                @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                    web = null;
                    view.destroy();
                    showFailure("界面进程已退出，请重新加载。");
                    return true;
                }
            });
            // WebView padding does not constrain the page viewport. Inset its parent so
            // sticky headers and fixed navigation remain inside the usable window.
            FrameLayout content = new FrameLayout(this);
            content.setBackgroundColor(Color.rgb(252, 252, 251));
            content.addView(web, new FrameLayout.LayoutParams(-1, -1));
            ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
                var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
            setContentView(content);
            ViewCompat.requestApplyInsets(content);
            web.loadUrl(NativePagePolicy.PAGE);

        } catch (Exception error) {
            showFailure(error.getMessage() == null ? "无法启动应用界面。" : error.getMessage());
        }
    }

    private WebResourceResponse image(String token) {
        try {
            var image = service.image(token);
            if (image == null) return blocked();
            // Glide owns image headers, disk cache and network work; the page receives only an opaque token.
            var target = Glide.with(getApplicationContext()).downloadOnly()
                    .load(image.url().startsWith("data:image/") ? image.url() : new GlideUrl(image.url(), () -> image.headers())).submit();
            File file;
            try { file = target.get(30, TimeUnit.SECONDS); }
            finally { Glide.with(getApplicationContext()).clear(target); }
            String mime;
            try (var input = new java.io.BufferedInputStream(new FileInputStream(file))) {
                mime = URLConnection.guessContentTypeFromStream(input);
            }
            return new WebResourceResponse(mime == null ? "application/octet-stream" : mime, null, new FileInputStream(file));
        } catch (Exception failure) { return blocked(); }
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", Map.of(), new ByteArrayInputStream(new byte[0]));
    }

    private void receive(String json) {
        if (closed || json == null || json.length() > 65536) return;
        String requestId = "";
        try {
            JSONObject request = new JSONObject(json);
            requestId = request.getString("requestId");
            String action = request.getString("action");
            if (!NativePagePolicy.validRequest(requestId, action, request.getInt("protocolVersion")))
                throw new IllegalArgumentException("不支持的请求或协议版本");
            JSONObject params = request.optJSONObject("params");
            if (request.has("params") && params == null) throw new IllegalArgumentException("请求参数必须为对象");
            JSONObject args = params == null ? new JSONObject() : params;
            if (!pending.add(requestId)) return;
            String id = requestId;
            long current = generation;
            worker.execute(() -> {
                try {
                    if (closed || current != generation) return;
                    JSONObject result = execute(action, args, current);
                    runOnUiThread(() -> {
                        if (closed || current != generation) return;
                        respond(id, result, null);
                        if ("bootstrap".equals(action)) {
                            boolean firstReady = !ready;
                            ready = true;
                            if (firstReady) {
                                com.fongmi.android.tv.utils.PermissionUtil.requestNotify(this);
                                com.fongmi.android.tv.Updater.create().start(this);
                            }
                            if (navigation != null) {
                                try { event("navigation.restore", new JSONObject(navigation)); }
                                catch (Exception invalid) { navigation = null; }
                            }
                            handleIntent(getIntent());
                        }
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> { if (!closed && current == generation) respond(id, null, error); });
                } finally { pending.remove(id); }
            });
        } catch (Exception error) {
            pending.remove(requestId);
            respond(requestId, null, error);
        }
    }

    private JSONObject execute(String action, JSONObject params, long current) throws Exception {
        switch (action) {
            case "environment.get": return snapshot(params);
            case "bootstrap": {
                JSONObject result = service.execute(action, params);
                result.put("environment", snapshot(params));
                return result;
            }
            case "navigation.get": return navigation == null ? new JSONObject() : new JSONObject(navigation);
            case "navigation.save": navigation = params.toString(); return new JSONObject().put("saved", true);
            case "app.exit": runOnUiThread(() -> { if (active(current)) finish(); }); return new JSONObject().put("handled", true);
            case "playback.live.open": {
                var channel = service.liveChannel(params.optString("channelId"));
                if (channel == null) throw new IllegalArgumentException("频道已变化，请刷新直播列表。");
                var config = com.fongmi.android.tv.api.config.LiveConfig.get();
                int groupIndex = config.getHome().getGroups().indexOf(channel.getGroup());
                int channelIndex = channel.getGroup().getChannel().indexOf(channel);
                if (groupIndex < 0 || channelIndex < 0) throw new IllegalArgumentException("频道已变化，请刷新直播列表。");
                Intent intent = new Intent(this, com.fongmi.android.tv.ui.activity.LiveActivity.class)
                        .putExtra("reactPlayback", true).putExtra("empty", false)
                        .putExtra("reactLiveGroupIndex", groupIndex).putExtra("reactLiveChannelIndex", channelIndex)
                        .putExtra("reactLiveConfigId", config.getConfig().getId());
                runOnUiThread(() -> { if (active(current)) startActivity(intent); });
                return new JSONObject().put("handled", true);
            }
            case "playback.open": {
                // detail.load validates the entity and ensures stale/deleted identities cannot be played.
                JSONObject detail = playbackDetail(params);
                JSONObject video = detail.getJSONObject("video");
                JSONObject environment = snapshot(new JSONObject());
                String override = environment.optString("displayOverride", "auto");
                String profile = "auto".equals(override) ? environment.getString("deviceProfile") : override;
                Intent intent = new Intent(this, VideoActivity.class)
                        .putExtra("key", video.getString("siteKey")).putExtra("id", video.getString("vodId"))
                        .putExtra("name", video.getString("title")).putExtra("pic", service.originalPicture(video.optString("pic")))
                        .putExtra("reactPlayback", true).putExtra("reactEmbeddedDetail", !"tv".equals(profile)).putExtra("reactDeviceProfile", profile)
                        .putExtra("reactSourceId", params.optString("sourceId"))
                        .putExtra("reactEpisodeId", params.optString("episodeId"));
                org.json.JSONArray candidates = params.optJSONArray("searchSources");
                if (candidates != null) {
                    if (candidates.length() > 500) throw new IllegalArgumentException("来源过多");
                    java.util.ArrayList<Bundle> choices = new java.util.ArrayList<>();
                    for (int i = 0; i < candidates.length(); i++) {
                        JSONObject candidate = candidates.getJSONObject(i);
                        if (!com.fongmi.android.tv.search.TitleGroups.titleKey(com.github.catvod.utils.Trans.t2s(candidate.optString("title"))).equals(
                                com.fongmi.android.tv.search.TitleGroups.titleKey(com.github.catvod.utils.Trans.t2s(video.getString("title"))))) continue;
                        Bundle choice = new Bundle();
                        choice.putString("key", candidate.optString("siteKey"));
                        choice.putString("id", candidate.optString("vodId"));
                        choice.putString("name", candidate.optString("title"));
                        choices.add(choice);
                    }
                    intent.putParcelableArrayListExtra("playbackChoices", choices);
                }
                if (params.optString("sourceId").isEmpty()) {
                    org.json.JSONArray sources = detail.getJSONArray("sources");
                    for (int i = 0; i < sources.length(); i++) {
                        if (sources.getJSONObject(i).optBoolean("netdisk")) {
                            intent.putExtra("reactSourceId", sources.getJSONObject(i).getString("id"));
                            break;
                        }
                    }
                }
                runOnUiThread(() -> { if (active(current)) startActivity(intent); });
                return new JSONObject().put("handled", true);
            }
            default:
                if (action.startsWith("update.") || "platform.open".equals(action)) {
                    var result = new java.util.concurrent.CompletableFuture<JSONObject>();
                    runOnUiThread(() -> {
                        try {
                            if (!active(current)) throw new IllegalStateException("Application page closed");
                            result.complete(NativePlatformActions.execute(this, action, params));
                        }
                        catch (Exception error) { result.completeExceptionally(error); }
                    });
                    return result.get(30, TimeUnit.SECONDS);
                }
                return service.execute(action, params);
        }
    }

    private boolean active(long current) { return !closed && current == generation && !isFinishing() && !isDestroyed(); }

    private JSONObject snapshot(JSONObject params) throws Exception {
        // Android owns physical device identity; React reports CSS dimensions after layout.
        double density = getResources().getDisplayMetrics().density;
        double width = params.optDouble("contentWidthCssPx", getResources().getDisplayMetrics().widthPixels / density);
        double height = params.optDouble("contentHeightCssPx", getResources().getDisplayMetrics().heightPixels / density);
        return environment.snapshot(this, com.github.catvod.utils.Prefers.getString("react_display_mode", "auto"), width, height);
    }
    private JSONObject playbackDetail(JSONObject params) throws Exception {
        org.json.JSONArray candidates = params.optJSONArray("searchSources");
        if (candidates != null && candidates.length() > 500) throw new IllegalArgumentException("来源过多");
        try {
            return service.execute("detail.load", params);
        } catch (com.fongmi.android.tv.api.loader.JarLoader.IncompatiblePluginException incompatible) {
            // A grouped search card represents a title, not an explicit source choice.
            // Only this known compatibility failure may select another source automatically.
            if (candidates == null || !params.optString("sourceId").isEmpty()
                    || !params.optString("episodeId").isEmpty()) throw incompatible;
            String title = null;
            for (int i = 0; i < candidates.length(); i++) {
                JSONObject candidate = candidates.getJSONObject(i);
                if (params.optString("siteKey").equals(candidate.optString("siteKey"))
                        && params.optString("vodId").equals(candidate.optString("vodId"))) {
                    title = com.fongmi.android.tv.search.TitleGroups.titleKey(com.github.catvod.utils.Trans.t2s(candidate.optString("title")));
                    break;
                }
            }
            if (title == null || title.isEmpty()) throw incompatible;
            for (int i = 0; i < candidates.length(); i++) {
                JSONObject candidate = candidates.getJSONObject(i);
                if (!title.equals(com.fongmi.android.tv.search.TitleGroups.titleKey(com.github.catvod.utils.Trans.t2s(candidate.optString("title"))))) continue;
                if (params.optString("siteKey").equals(candidate.optString("siteKey"))
                        && params.optString("vodId").equals(candidate.optString("vodId"))) continue;
                JSONObject alternative = new JSONObject(params.toString())
                        .put("siteKey", candidate.optString("siteKey")).put("vodId", candidate.optString("vodId"));
                try { return service.execute("detail.load", alternative); }
                catch (Exception unavailable) {
                    android.util.Log.w("NativeApp", "Grouped playback alternative unavailable: " + unavailable.getClass().getSimpleName());
                }
            }
            throw incompatible;
        }
    }

    private void respond(String id, JSONObject result, Exception error) {
        try {
            JSONObject payload = new JSONObject().put("requestId", id);
            if (error == null) payload.put("result", result);
            else payload.put("error", new JSONObject().put("code", "NATIVE_ERROR").put("message",
                    error instanceof IllegalArgumentException ? error.getMessage() : "操作失败，请重试或检查资源配置。"));
            if (error != null) android.util.Log.w("NativeApp", "Native request failed: " + error.getClass().getSimpleName());
            dispatch("native-app-response", payload);
        } catch (Exception invalid) { showFailure("应用通信失败，请重试。"); }
    }
    private void event(String type, JSONObject value) {
        runOnUiThread(() -> {
            try { dispatch("native-app-event", new JSONObject().put("type", type).put("payload", value)); }
            catch (Exception ignored) { android.util.Log.w("NativeApp", "Cannot publish event " + type); }
        });
    }
    private void dispatch(String name, JSONObject detail) {
        if (!closed && web != null && NativePagePolicy.PAGE.equals(web.getUrl()))
            web.evaluateJavascript("window.dispatchEvent(new CustomEvent(" + JSONObject.quote(name) + ",{detail:" + detail + "}))", null);
    }
    private void handleIntent(Intent intent) {
        if (intent == null) return;
        int tab = intent.getIntExtra("home_tab", -1);
        if (tab != -1) {
            intent.removeExtra("home_tab");
            try {
                String name = getResources().getResourceEntryName(tab);
                String route = switch (name) { case "recent" -> "recent"; case "keep" -> "favorites"; case "my" -> "my"; default -> "home"; };
                event("navigation.route", new JSONObject().put("route", route));
            } catch (Exception invalid) { android.util.Log.w("NativeApp", "Cannot restore home tab"); }
        }
        if (intent.getAction() == null) return;
        String action = intent.getAction();
        String value = Intent.ACTION_SEARCH.equals(action) ? intent.getStringExtra(SearchManager.QUERY)
                : Intent.ACTION_SEND.equals(action) ? intent.getStringExtra(Intent.EXTRA_TEXT) : null;
        intent.setAction(null);
        if (Intent.ACTION_VIEW.equals(action) && intent.getData() != null) {
            if (!com.fongmi.android.tv.utils.FileChooser.isFileSource(intent.getData())) {
                openFile(intent.getData());
                return;
            }
            com.fongmi.android.tv.utils.PermissionUtil.requestFile(this, granted ->
                    com.fongmi.android.tv.utils.FileChooser.getUri(intent, uri -> {
                        if ("text/plain".equals(intent.getType()) || uri.getPath() != null && uri.getPath().toLowerCase(java.util.Locale.ROOT).endsWith(".m3u")) {
                            worker.execute(() -> {
                                try {
                                    service.importLive(uri);
                                    event("navigation.live", new JSONObject());
                                } catch (Exception failure) { event("app.error", errorMessage("直播文件导入失败，请检查文件。")); }
                            });
                        } else openFile(uri);
                    }));
        } else if (Intent.ACTION_SEND.equals(action) && value != null && value.length() <= 16384) {
            Uri uri = com.fongmi.android.tv.utils.UrlUtil.uri(value);
            if (com.fongmi.android.tv.utils.FileChooser.isFileSource(uri))
                com.fongmi.android.tv.utils.FileChooser.getFileUri(uri, this::openFile);
            else openFile(Uri.parse(com.fongmi.android.tv.utils.Sniffer.getUrl(value)));
        } else if (Intent.ACTION_SEARCH.equals(action) && value != null && value.length() <= 200) {
            try { event("navigation.search", new JSONObject().put("keyword", value)); }
            catch (Exception ignored) { android.util.Log.w("NativeApp", "Cannot open search"); }
        }
    }
    private void showFailure(String message) {
        if (closed || isFinishing()) return;
        generation++;
        ready = false;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 48, 32, 32);
        TextView text = new TextView(this);
        text.setText(message);
        layout.addView(text);
        Button retry = new Button(this);
        retry.setText("重新加载");
        retry.setOnClickListener(view -> loadPage());
        layout.addView(retry);
        Button settings = new Button(this);
        settings.setText("系统 WebView 设置");
        settings.setOnClickListener(view -> {
            var provider = WebViewCompat.getCurrentWebViewPackage(this);
            if (provider != null) startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + provider.packageName)));
        });
        layout.addView(settings);
        setContentView(layout);
    }
    private static JSONObject errorMessage(String message) {
        JSONObject result = new JSONObject();
        try { result.put("message", message); } catch (Exception ignored) { }
        return result;
    }
    private void openFile(Uri uri) {
        if (closed || isFinishing()) return;
        startActivity(new Intent(this, VideoActivity.class).putExtra("key", com.fongmi.android.tv.api.SiteApi.PUSH)
                .putExtra("id", uri.toString()).putExtra("name", com.fongmi.android.tv.utils.FileUtil.getDisplayName(uri))
                .putExtra("reactPlayback", true));
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 614 && resultCode == RESULT_OK) {
            com.fongmi.android.tv.utils.FileChooser.getUri(data, uri -> {
                if (closed || isFinishing()) return;
                openFile(uri);
            });
        }
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (ready) handleIntent(intent);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        environment.recordInput(event);
        return super.dispatchKeyEvent(event);
    }
    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent event) {
        environment.recordInput(event);
        return super.dispatchGenericMotionEvent(event);
    }
    @Override public void onConfigurationChanged(@NonNull Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (ready) try { event("environment.changed", snapshot(new JSONObject())); }
        catch (Exception invalid) { android.util.Log.w("NativeApp", "Cannot publish environment"); }
    }
    @Override protected void onResume() {
        super.onResume();
        if ("mobile".equals(com.fongmi.android.tv.BuildConfig.FLAVOR)) NativePlatformLifecycle.start(this);
        if (web != null) web.onResume();
        if (ready) event("app.resume", new JSONObject());
    }
    @Override protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }
    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        if (navigation != null) state.putString("reactNavigation", navigation);
        super.onSaveInstanceState(state);
    }
    @Override protected void onDestroy() {
        closed = true;
        worker.shutdownNow();
        if (service != null) service.close();
        if (web != null) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) WebViewCompat.removeWebMessageListener(web, "NativeApp");
            web.stopLoading(); web.destroy(); web = null;
        }
        super.onDestroy();
    }
}
