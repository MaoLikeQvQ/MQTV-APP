package com.fongmi.android.tv.webui;

import android.app.SearchManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.AppPalette;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.webui.environment.DeviceEnvironment;
import com.fongmi.android.tv.webui.service.NativeAppService;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.json.JSONObject;

import java.util.Set;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Local React application host, shared by phone, tablet and television builds. */
public final class NativeAppActivity extends NativePlaybackHost {
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32));
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private NativeAppService service;
    private DeviceEnvironment environment;
    private SubscriptionReceiver subscriptionReceiver;
    private boolean foreground;
    private NextRenderer renderer;
    private FrameLayout content;
    // Only remember files explicitly picked in this Activity. Never send a URI to JS.
    private final LinkedHashMap<String, Uri> pickedFiles = new LinkedHashMap<>();
    private boolean ready;
    private volatile boolean closed;
    private volatile long generation;
    // Only the main thread owns the current launch. A slow source may ignore interrupts.
    private String openingId;
    private Future<?> openingTask;

    @Override protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        AppPalette.apply(this);
        super.onCreate(savedInstanceState);
        environment = new DeviceEnvironment(this);
        service = new NativeAppService(this, this::event);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (handleInlineBack()) return;
                cancelPlayback();
                if (ready) dispatch("native-app-back", new JSONObject());
                else finish();
            }
        });
        try { NativePlatformLifecycle.start(this); }
        catch (RuntimeException error) { android.util.Log.w("NativeApp", "Renderer startup failed", error); }
        try {
            renderer = NextRenderer.create(this);
            mount(renderer.view());
            renderer.start();
        } catch (RuntimeException error) {
            android.util.Log.e("NativeApp", "Cannot start React Native", error);
            showFailure("无法启动应用界面，请重试。");
        }
    }

    NativeAppService.ImageRequest poster(String token) {
        return closed || !token.matches("[a-fA-F0-9-]{36}") ? null : service.image(token);
    }

    private void mount(View view) {
        content = new FrameLayout(this);
        content.setBackgroundColor(AppPalette.color(this, R.attr.mqPaper));
        content.addView(view, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(content, (parent, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.ime());
            parent.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(content);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), content);
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        if (environment.isTelevision()) {
            bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsetsCompat.Type.systemBars());
        }
        ViewCompat.requestApplyInsets(content);
    }

    void receive(String json) {
        if (closed || json == null || json.length() > 65536) return;
        String requestId = "";
        try {
            JSONObject request = new JSONObject(json);
            requestId = request.getString("requestId");
            String action = request.getString("action");
            if (!NativeRequestPolicy.validRequest(requestId, action, request.getInt("protocolVersion")))
                throw new IllegalArgumentException("不支持的请求或协议版本");
            JSONObject params = request.optJSONObject("params");
            if (request.has("params") && params == null) throw new IllegalArgumentException("请求参数必须为对象");
            JSONObject args = params == null ? new JSONObject() : params;
            if (!pending.add(requestId)) return;
            String id = requestId;
            long current = generation;
            if ("playback.close".equals(action) || "playback.select".equals(action)) {
                boolean handled = inlineAction(action, args);
                pending.remove(id);
                respond(id, new JSONObject().put("handled", handled), null);
                return;
            }
            if ("playback.cancel".equals(action)) {
                boolean matched = args.optString("openingId").equals(openingId);
                if (matched) cancelPlayback();
                pending.remove(id);
                respond(id, new JSONObject().put("cancelled", matched), null);
                return;
            }
            if ("playback.open".equals(action) || "playback.live.open".equals(action)) {
                cancelPlayback();
                openingTask = worker.submit(() -> {
                    try {
                        Intent intent = playbackIntent(action, args);
                        runOnUiThread(() -> finishOpening(id, current, intent, null));
                    } catch (Exception failure) {
                        runOnUiThread(() -> finishOpening(id, current, null, failure));
                    }
                });
                openingId = id;
                return;
            }
            worker.execute(() -> {
                try {
                    if (closed || current != generation) return;
                    JSONObject result = execute(action, args, current);
                    runOnUiThread(() -> {
                        if (closed || current != generation) return;
                        if ("settings.set".equals(action)) refreshInlinePreference(args.optString("key"));
                        if ("favorites.set".equals(action)) refreshInlinePreference("favorite");
                        respond(id, result, null);
                        if ("bootstrap".equals(action)) {
                            boolean firstReady = !ready;
                            ready = true;
                            if (firstReady) {
                                com.fongmi.android.tv.utils.PermissionUtil.requestNotify(this);
                                var updater = com.fongmi.android.tv.Updater.create();
                                updater.state().observe(this, state -> event("update.state", new JSONObject(java.util.Map.of(
                                        "version", state.version(), "checking", state.checking(),
                                        "downloading", state.downloading(), "progress", state.progress(), "ready", state.ready()))));
                                updater.start(this);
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
            case "subscription.qr.create": {
                if (!environment.isTelevision()) throw new IllegalArgumentException("仅支持电视端扫码输入");
                var receiver = SubscriptionReceiver.open();
                try {
                    JSONObject code = receiver.code();
                    synchronized (this) {
                        if (!foreground || !active(current)) throw new IllegalStateException();
                        closeReceiver();
                        subscriptionReceiver = receiver;
                    }
                    return code;
                } catch (Exception error) {
                    receiver.close();
                    throw error;
                }
            }
            case "subscription.qr.poll":
            case "subscription.qr.cancel": {
                synchronized (this) {
                    boolean matches = subscriptionReceiver != null && subscriptionReceiver.matches(params.getString("id"));
                    if ("subscription.qr.cancel".equals(action)) {
                        if (matches) closeReceiver();
                        return new JSONObject().put("cancelled", matches);
                    }
                    return matches ? subscriptionReceiver.poll() : new JSONObject().put("state", "expired");
                }
            }
            case "environment.get": return snapshot(params);
            case "theme.set": {
                String id = params.getString("id");
                AppPalette.save(this, id);
                runOnUiThread(() -> {
                    if (!active(current)) return;
                    AppPalette.apply(this);
                    content.setBackgroundColor(AppPalette.color(this, R.attr.mqPaper));
                });
                return new JSONObject().put("id", id);
            }
            case "bootstrap": {
                JSONObject result = service.execute(action, params);
                result.put("environment", snapshot(params));
                return result;
            }
            case "app.exit": runOnUiThread(() -> { if (active(current)) finish(); }); return new JSONObject().put("handled", true);
            case "local.list": {
                var items = new org.json.JSONArray();
                LinkedHashMap<String, Uri> snapshot;
                synchronized (pickedFiles) { snapshot = new LinkedHashMap<>(pickedFiles); }
                if (!Setting.isIncognito()) for (var entry : snapshot.entrySet()) {
                    items.put(new JSONObject().put("id", entry.getKey())
                            .put("name", FileUtil.getDisplayName(entry.getValue(), "本地视频")));
                }
                return new JSONObject().put("items", items);
            }
            case "local.play": {
                Uri uri;
                synchronized (pickedFiles) { uri = pickedFiles.get(params.getString("id")); }
                if (uri == null || Setting.isIncognito()) throw new IllegalArgumentException("请重新选择文件");
                runOnUiThread(() -> { if (active(current)) openFile(uri); });
                return new JSONObject().put("handled", true);
            }
            case "offline.play": {
                Uri file = service.offlineFile(params);
                runOnUiThread(() -> { if (active(current)) openFile(file); });
                return new JSONObject().put("handled", true);
            }
            default:
                if ("update.check".equals(action) || "platform.open".equals(action) || "authorization.qr.open".equals(action)) {
                    var result = new java.util.concurrent.CompletableFuture<JSONObject>();
                    runOnUiThread(() -> {
                        try {
                            if (!active(current)) throw new IllegalStateException("Application page closed");
                            result.complete("authorization.qr.open".equals(action)
                                    ? service.openAuthorization(this, params)
                                    : NativePlatformActions.execute(this, action, params));
                        }
                        catch (Exception error) { result.completeExceptionally(error); }
                    });
                    return result.get(30, TimeUnit.SECONDS);
                }
                return service.execute(action, params);
        }
    }

    private void cancelPlayback() {
        if (openingTask == null) return;
        openingTask.cancel(true);
        finishOpening(openingId, generation, null, null);
    }

    private void finishOpening(String id, long current, Intent intent, Exception failure) {
        if (!id.equals(openingId)) return;
        openingTask = null;
        openingId = null;
        pending.remove(id);
        if (!active(current)) return;
        try {
            boolean inline = intent != null && openInline(content, intent);
            if (intent != null && !inline) startActivity(intent);
            respond(id, new JSONObject().put("handled", intent != null).put("inline", inline), failure);
        } catch (Exception error) {
            respond(id, null, error);
        }
    }

    private Intent playbackIntent(String action, JSONObject params) throws Exception {
        switch (action) {
            case "playback.live.open": {
                var channel = service.liveChannel(params.optString("channelId"));
                if (channel == null) throw new IllegalArgumentException("频道已变化，请刷新直播列表。");
                var config = com.fongmi.android.tv.api.config.LiveConfig.get();
                int groupIndex = identityIndex(config.getHome().getGroups(), channel.getGroup());
                int channelIndex = identityIndex(channel.getGroup().getChannel(), channel);
                if (groupIndex < 0 || channelIndex < 0) throw new IllegalArgumentException("频道已变化，请刷新直播列表。");
                Intent intent = new Intent(this, com.fongmi.android.tv.ui.activity.LiveActivity.class)
                        .putExtra("reactPlayback", true).putExtra("empty", false)
                        .putExtra("reactLiveGroupIndex", groupIndex).putExtra("reactLiveChannelIndex", channelIndex)
                        .putExtra("reactLiveConfigId", config.getConfig().getId());
                return intent;
            }
            case "playback.open": {
                boolean resume = params.optBoolean("resume") && params.optString("sourceId").isEmpty()
                        && params.optString("episodeId").isEmpty();
                JSONObject video = resume ? service.resumeVideo(params) : null;
                if (video == null) video = playbackDetail(params).getJSONObject("video");
                Intent intent = new Intent(this, VideoActivity.class)
                        .putExtra("key", video.getString("siteKey")).putExtra("id", video.getString("vodId"))
                        .putExtra("name", video.getString("title")).putExtra("pic", service.originalPicture(video.optString("pic")))
                        .putExtra("reactPlayback", true)
                        .putExtra("inlineSlot", params.optString("inlineSlot"))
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
                return intent;
            }
            default: throw new IllegalArgumentException("不支持的播放请求");
        }
    }

    private static int identityIndex(java.util.List<?> list, Object selected) {
        for (int i = 0; i < list.size(); i++) if (list.get(i) == selected) return i;
        return -1;
    }

    private boolean active(long current) { return !closed && current == generation && !isFinishing() && !isDestroyed(); }

    private JSONObject snapshot(JSONObject params) throws Exception {
        // Use logical dimensions while keeping the existing bridge parameter names.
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
    @Override void event(String type, JSONObject value) {
        runOnUiThread(() -> {
            try { dispatch("native-app-event", new JSONObject().put("type", type).put("payload", value)); }
            catch (Exception ignored) { android.util.Log.w("NativeApp", "Cannot publish event " + type); }
        });
    }
    private void dispatch(String name, JSONObject detail) {
        if (!closed && renderer != null) renderer.send(name, detail.toString());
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
        closeReceiver();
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
        retry.setOnClickListener(view -> recreate());
        layout.addView(retry);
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
                if (!Setting.isIncognito()) synchronized (pickedFiles) {
                    pickedFiles.values().remove(uri);
                    if (pickedFiles.size() >= 20) pickedFiles.remove(pickedFiles.keySet().iterator().next());
                    pickedFiles.put(UUID.randomUUID().toString(), uri);
                }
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
        if (renderer != null) renderer.changed();
        if (ready) try { event("environment.changed", snapshot(new JSONObject())); }
        catch (Exception invalid) { android.util.Log.w("NativeApp", "Cannot publish environment"); }
    }
    @Override protected void onResume() {
        super.onResume();
        synchronized (this) { foreground = true; }
        if (!inlineFullscreen() && "mobile".equals(com.fongmi.android.tv.BuildConfig.FLAVOR)) NativePlatformLifecycle.start(this);
        if (renderer != null) renderer.resume();
        EventBus.getDefault().register(this);
        if (ready) event("app.resume", new JSONObject());
    }
    // The player's final history write may finish after the activity has resumed.
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onLibraryRefresh(RefreshEvent refresh) {
        if (ready && refresh.getType() == RefreshEvent.Type.HISTORY) event("history.changed", new JSONObject());
    }
    private synchronized void closeReceiver() {
        if (subscriptionReceiver != null) subscriptionReceiver.close();
        subscriptionReceiver = null;
    }
    @Override protected void onPause() {
        synchronized (this) {
            foreground = false;
            closeReceiver();
        }
        cancelPlayback();
        EventBus.getDefault().unregister(this);
        if (renderer != null) renderer.pause();
        super.onPause();
    }
    @Override protected void onDestroy() {
        closed = true;
        closeInline();
        worker.shutdownNow();
        if (renderer != null) renderer.close();
        if (service != null) service.close();
        super.onDestroy();
    }
}
