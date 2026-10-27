package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.MobileHomeFeed;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.ui.activity.PlaybackActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.dialog.ControlDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Uses the real VideoActivity, service and decoding engine with an explicit local CMS fixture. */
final class NativeControlsProbe {
    private final Instrumentation test;
    private VideoActivity activity;
    private WebView web;
    private PlayerManager player;
    private Config previousConfig;
    private String trafficUrl;
    private java.util.concurrent.ScheduledExecutorService heartbeat;
    private final java.util.concurrent.atomic.AtomicLong maxMainDelayMs = new java.util.concurrent.atomic.AtomicLong();
    private NativeControlsProbe(Instrumentation test) { this.test = test; }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private <T> T main(Callable<T> action) throws Exception {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        test.runOnMainSync(() -> { try { value.set(action.call()); } catch (Throwable caught) { error.set(caught); } });
        if (error.get() != null) throw new IllegalStateException(error.get());
        return value.get();
    }
    private void waitFor(String name, Callable<Boolean> condition) throws Exception {
        long end = SystemClock.elapsedRealtime() + 20000;
        while (SystemClock.elapsedRealtime() < end) {
            if (main(condition)) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Timeout: " + name);
    }
    private String js(String expression) throws Exception {
        AtomicReference<String> value = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        main(() -> { web.evaluateJavascript(expression, raw -> { value.set(raw); done.countDown(); }); return null; });
        check(done.await(5, TimeUnit.SECONDS), "JavaScript callback missing");
        return value.get();
    }
    private void dom(String expression) throws Exception {
        long end = SystemClock.elapsedRealtime() + 12000;
        while (SystemClock.elapsedRealtime() < end) {
            if ("true".equals(js("Boolean(" + expression + ")"))) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("DOM condition failed: " + expression);
    }
    private void click(String label) throws Exception {
        js("window.dispatchEvent(new Event('native-player-show'))");
        String selector = "Array.from(document.querySelectorAll('button,[role=menuitem]')).find(b=>b.getAttribute('aria-label')==="
                + JSONObject.quote(label) + " || b.textContent.trim()===" + JSONObject.quote(label) + ")";
        dom(selector);
        js(selector + ".click()");
        SystemClock.sleep(150);
    }
    private void screenshot(String name) throws Exception {
        SystemClock.sleep(400);
        File directory = new File(test.getTargetContext().getExternalFilesDir(null), "native-controls");
        check(directory.exists() || directory.mkdirs(), "Cannot create output directory");
        Bitmap bitmap = test.getUiAutomation().takeScreenshot();
        check(bitmap != null, "No screenshot");
        try (FileOutputStream stream = new FileOutputStream(new File(directory, name + ".png"))) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream); }
        finally { bitmap.recycle(); }
    }
    private void touch(int action, float x, float y, long down) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { check(test.getUiAutomation().injectInputEvent(event, true), "Touch injection failed"); }
        finally { event.recycle(); }
    }
    private void tapVideoBackground() throws Exception {
        int[] area = main(() -> { int[] p = new int[2]; web.getLocationOnScreen(p); return new int[]{p[0], p[1], web.getWidth(), web.getHeight()}; });
        long down = SystemClock.uptimeMillis();
        float x = area[0] + area[2] * .12f, y = area[1] + area[3] * .35f;
        touch(MotionEvent.ACTION_DOWN, x, y, down);
        touch(MotionEvent.ACTION_UP, x, y, down);
    }
    private void checkVisibilityAndBuffering() throws Exception {
        js("window.dispatchEvent(new Event('native-player-show'))");
        dom("document.querySelector('[data-controls-visible=true]')");
        tapVideoBackground();
        dom("document.querySelector('[data-controls-visible=false]')");
        tapVideoBackground();
        dom("document.querySelector('[data-controls-visible=true]')");
        SystemClock.sleep(3500);
        dom("document.querySelector('[data-controls-visible=false]')");
        var show = VideoActivity.class.getDeclaredMethod("showProgress");
        var hide = VideoActivity.class.getDeclaredMethod("hideProgress");
        show.setAccessible(true); hide.setAccessible(true);
        main(() -> { show.invoke(activity); return null; });
        dom("document.querySelectorAll('[role=progressbar]').length===1 && document.querySelector('.player-status').textContent.includes('缓冲中')");
        main(() -> {
            var bindingField = VideoActivity.class.getDeclaredField("mBinding");
            bindingField.setAccessible(true);
            Object binding = bindingField.get(activity);
            Object progress = binding.getClass().getField("progress").get(binding);
            View root = (View) progress.getClass().getMethod("getRoot").invoke(progress);
            check(root.getVisibility() == View.GONE, "Legacy buffering overlay is still visible");
            hide.invoke(activity);
            return null;
        });
        dom("!document.querySelector('.player-status')");
        js("window.dispatchEvent(new Event('native-player-show'))");
    }
    private void seekWithTouch() throws Exception {
        String raw = js("JSON.stringify((()=>{const r=document.querySelector('[aria-label=\"播放进度\"]').closest('.MuiSlider-root').getBoundingClientRect(); return {x:r.x,y:r.y,w:r.width,h:r.height,dpr:devicePixelRatio}})())");
        JSONObject slider = new JSONObject(new JSONArray("[" + raw + "]").getString(0));
        int[] origin = main(() -> { int[] p = new int[2]; web.getLocationOnScreen(p); return p; });
        float density = (float) slider.getDouble("dpr");
        float x = origin[0] + (float) (slider.getDouble("x") + slider.getDouble("w") * .55) * density;
        float y = origin[1] + (float) (slider.getDouble("y") + slider.getDouble("h") / 2) * density;
        long down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, x, y, down);
        touch(MotionEvent.ACTION_UP, x, y, down);
        waitFor("React seek changes actual player position", () -> player.getPosition() > player.getDuration() * .4);
    }
    private String checkDrawerFrames() throws Exception {
        js("window.drawerFrames=[];window.drawerSampleDone=false;document.querySelector('[aria-label=\"选集\"]').click();"
                + "(()=>{const start=performance.now();function sample(){const d=document.querySelector('[role=dialog]');"
                + "if(d){const r=d.getBoundingClientRect();drawerFrames.push({x:r.x,right:r.right,w:r.width,scroll:document.querySelector(\'.player-controls\').parentElement.scrollLeft,t:performance.now()-start});}"
                + "if(performance.now()-start<700)requestAnimationFrame(sample);else window.drawerSampleDone=true;}requestAnimationFrame(sample);})()");
        dom("window.drawerSampleDone");
        String frames = js("JSON.stringify(window.drawerFrames)");
        android.util.Log.i("NativeControlsProbe", "Drawer animation frames: " + frames);
        dom("drawerFrames.length>2 && Math.abs(drawerFrames.at(-1).right-innerWidth)<1 && drawerFrames.every(f=>f.x>=drawerFrames.at(-1).x-1 && f.scroll===0)");
        return frames;
    }
    private void checkBufferingSpeed(String name) throws Exception {
        var show = VideoActivity.class.getDeclaredMethod("showProgress");
        var hide = VideoActivity.class.getDeclaredMethod("hideProgress");
        show.setAccessible(true); hide.setAccessible(true);
        click("播放");
        waitFor("playing before buffering UI check", player::isPlaying);
        main(() -> { show.invoke(activity); return null; });
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread download = new Thread(() -> {
            try {
                java.net.URLConnection connection = new java.net.URL(trafficUrl).openConnection();
                connection.setConnectTimeout(5000); connection.setReadTimeout(5000);
                try (var input = connection.getInputStream()) {
                    byte[] bytes = new byte[8192];
                    while (input.read(bytes) != -1) { }
                }
            } catch (Throwable error) { failure.set(error); }
        });
        download.start();
        try {
            js("window.dispatchEvent(new Event('native-player-show'))");
            dom("(()=>{const n=document.querySelector('.player-network-speed');return n && parseFloat(n.textContent)>0 && /[KM]B\\/s/.test(n.textContent);})()");
            dom("(()=>{const s=document.querySelector('.player-status').getBoundingClientRect();return Math.abs(s.x+s.width/2-innerWidth/2)<1 && Math.abs(s.y+s.height/2-innerHeight/2)<1 && document.querySelectorAll('[role=progressbar]').length===1 && document.querySelectorAll('.player-center button').length===3;})()");
            click("暂停");
            waitFor("pause remains actionable during buffering", () -> !player.isPlaying());
            dom("document.querySelector('[aria-label=\"播放\"]') && document.querySelector('.player-status')");
            dom("['.player-main-button','.player-speed-button','.player-status'].every(selector=>getComputedStyle(document.querySelector(selector)).backgroundColor==='rgba(0, 0, 0, 0)')");
            screenshot(name);
            js("window.dispatchEvent(new Event('native-player-hide'))");
            dom("document.querySelector('.player-status-overlay .player-network-speed') && document.querySelectorAll('[role=progressbar]').length===1");
            dom("getComputedStyle(document.querySelector('.player-controls')).opacity==='0'");
            dom("(()=>{const r=document.querySelector('.player-status').getBoundingClientRect();return Math.abs(r.x+r.width/2-innerWidth/2)<1 && Math.abs(r.y+r.height/2-innerHeight/2)<1;})()");
            screenshot(name + "-hidden");
            tapVideoBackground();
            dom("getComputedStyle(document.querySelector('.player-controls')).opacity==='1' && document.querySelector('.player-network-speed')");
            check(js("getComputedStyle(document.querySelector('.player-controls')).transitionProperty").contains("opacity"), "Controls have no fade transition");
        } finally {
            download.join(10000);
            main(() -> { hide.invoke(activity); return null; });
            check(!download.isAlive() && failure.get() == null, "Real speed fixture failed: " + failure.get());
        }
        dom("!document.querySelector('.player-status')");
        js("window.dispatchEvent(new Event('native-player-show'))");
    }
    private void checkMyPage() throws Exception {
        HomeActivity home = (HomeActivity) test.startActivitySync(new Intent(test.getTargetContext(), HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        try {
            main(() -> { home.change(1); return null; });
            waitFor("My resource rows visible", () -> home.findViewById(R.id.resource_period) != null
                    && home.findViewById(R.id.resource_period).isShown());
            main(() -> {
                var group = (android.view.ViewGroup) home.findViewById(R.id.resource_period).getParent();
                check(group.getChildCount() == 4, "My page still contains resource tips");
                check(home.findViewById(R.id.resources).isShown(), "Resource update entry missing");
                home.findViewById(R.id.resource_period).performClick();
                return null;
            });
            test.waitForIdleSync();
            check(test.getUiAutomation().getRootInActiveWindow().findAccessibilityNodeInfosByText("每七天").size() > 0,
                    "Resource period choices missing");
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            screenshot("my-without-resource-tips-2k");
        } finally {
            main(() -> { home.finish(); return null; });
        }
    }
    private void checkSearchButton() throws Exception {
        SearchActivity search = (SearchActivity) test.startActivitySync(new Intent(test.getTargetContext(), SearchActivity.class)
                .putExtra("keyword", "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            android.util.TypedValue style = new android.util.TypedValue();
            check(main(() -> search.getTheme().resolveAttribute(android.R.attr.windowAnimationStyle, style, true))
                    && style.resourceId == R.style.Cinema_PageAnimations, "Activity is not using horizontal page animations");
            int[] translations = {0};
            AtomicReference<String> animationError = new AtomicReference<>();
            androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks observer = new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                @Override public void onFragmentViewCreated(androidx.fragment.app.FragmentManager fm, androidx.fragment.app.Fragment fragment, View view, Bundle saved) {
                    if (!fragment.getClass().getSimpleName().equals("CollectFragment")) return;
                    view.getViewTreeObserver().addOnPreDrawListener(() -> {
                        android.view.animation.Animation animation = view.getAnimation();
                        if (animation != null) {
                            if (animation instanceof android.view.animation.TranslateAnimation) translations[0]++;
                            else animationError.set("Unexpected page animation: " + animation.getClass().getSimpleName());
                        }
                        return true;
                    });
                }
            };
            main(() -> { search.getSupportFragmentManager().registerFragmentLifecycleCallbacks(observer, false); return null; });
            waitFor("search submit visible", () -> search.findViewById(R.id.submit) != null && search.findViewById(R.id.submit).isShown());
            main(() -> { search.findViewById(R.id.submit).performClick(); return null; });
            check(main(() -> search.getSupportFragmentManager().findFragmentByTag("CollectFragment")) == null, "Empty search submitted");
            main(() -> { com.fongmi.android.tv.utils.Util.hideKeyboard(search.findViewById(R.id.keyword)); return null; });
            screenshot("search-button-empty-2k");
            main(() -> { ((android.widget.EditText) search.findViewById(R.id.keyword)).setText("  粪作猎手挑战神作  "); return null; });
            SystemClock.sleep(400);
            screenshot("search-button-input-2k");
            // Touch the actual button instead of invoking the fragment's search method.
            int[] center = main(() -> { View button = search.findViewById(R.id.submit); int[] p = new int[2]; button.getLocationOnScreen(p); return new int[]{p[0]+button.getWidth()/2,p[1]+button.getHeight()/2}; });
            long down = SystemClock.uptimeMillis();
            touch(MotionEvent.ACTION_DOWN, center[0], center[1], down);
            touch(MotionEvent.ACTION_UP, center[0], center[1], down);
            waitFor("button opens results", () -> search.getSupportFragmentManager().findFragmentByTag("CollectFragment") != null);
            check(main(() -> translations[0]) > 0 && animationError.get() == null, "Search page did not use pure translation: " + animationError.get());
            waitFor("button finds title in persisted resource pool", () -> {
                var fragment = search.getSupportFragmentManager().findFragmentByTag("CollectFragment");
                var adapterField = fragment.getClass().getDeclaredField("mAdapter");
                adapterField.setAccessible(true);
                Object adapter = adapterField.get(fragment);
                var groups = adapter.getClass().getDeclaredField("groups");
                groups.setAccessible(true);
                return !((java.util.List<?>) groups.get(adapter)).isEmpty();
            });
            check(main(() -> ((android.widget.EditText) search.findViewById(R.id.keyword)).getText().toString().trim()).equals("粪作猎手挑战神作"), "Search keyword changed");
            screenshot("search-button-results-2k");
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            waitFor("search back returns input", () -> search.getSupportFragmentManager().findFragmentByTag("CollectFragment") == null
                    && search.findViewById(R.id.keyword).isShown());
            main(() -> { search.getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(observer); return null; });
        } finally { main(() -> { search.finish(); return null; }); }
    }
    private void checkPageAnimationMatrices() throws Exception {
        main(() -> {
            for (int resource : new int[]{R.anim.page_enter_right, R.anim.page_exit_left, R.anim.page_enter_left, R.anim.page_exit_right}) {
                android.view.animation.Animation animation = android.view.animation.AnimationUtils.loadAnimation(test.getTargetContext(), resource);
                check(animation instanceof android.view.animation.TranslateAnimation, "Page transition includes more than translation");
                animation.initialize(1440, 3200, 1440, 3200);
                animation.setStartTime(0);
                boolean moved = false;
                for (long time = 0; time <= 220; time += 22) {
                    android.view.animation.Transformation transform = new android.view.animation.Transformation();
                    animation.getTransformation(time, transform);
                    float[] matrix = new float[9];
                    transform.getMatrix().getValues(matrix);
                    check(matrix[0] == 1 && matrix[4] == 1 && matrix[1] == 0 && matrix[3] == 0
                            && matrix[5] == 0 && transform.getAlpha() == 1, "Page transition scales, rotates or fades");
                    moved |= Math.abs(matrix[2]) > 1;
                }
                check(moved, "Page transition never moved horizontally");
            }
            return null;
        });
    }
    private void run(Bundle args, Bundle result) throws Exception {
        boolean remote = "true".equals(args.getString("remotePlayback"));
        checkPageAnimationMatrices();
        if (!remote) trafficUrl = args.getString("fixtureConfig").replace("/config", "/traffic");
        String sourceKey = "control_a", videoId = "control_a_1", videoName = "控件对接测试";
        if (remote) {
            check(MobileHomeFeed.initialized(), "Initialize real resources before remote playback probe");
            Vod video = MobileHomeFeed.page(MobileHomeFeed.PREFIX + "recommend", "1", false).getList().get(0);
            sourceKey = video.getSiteKey(); videoId = video.getId(); videoName = video.getName();
        } else {
        previousConfig = Config.vod();
        // Restore the real pool after older probe runs that left their fixture selected.
        if (java.util.Objects.equals(previousConfig.getUrl(), args.getString("fixtureConfig")))
            previousConfig = Config.find(ResourceUpdates.URL, "资源池", 0);
        CountDownLatch loaded = new CountDownLatch(1);
        boolean[] ok = {false};
        VodConfig.load(Config.create(0, args.getString("fixtureConfig")), new Callback() {
            @Override public void success() { ok[0] = true; loaded.countDown(); }
            @Override public void error(String message) { loaded.countDown(); }
        });
        check(loaded.await(20, TimeUnit.SECONDS) && ok[0], "CMS fixture did not load");
        }
        ArrayList<Bundle> choices = new ArrayList<>();
        for (String key : new String[]{"control_a", "control_b"}) {
            Bundle choice = new Bundle();
            choice.putString("key", key); choice.putString("id", key + "_1"); choice.putString("name", "控件对接测试"); choices.add(choice);
        }
        Intent intent = new Intent(test.getTargetContext(), VideoActivity.class).putExtra("key", sourceKey)
                .putExtra("id", videoId).putExtra("name", videoName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!remote) intent.putParcelableArrayListExtra("playbackChoices", choices);
        long launchStart = 0;
        if ("true".equals(args.getString("startupOnly"))) {
            SearchActivity search = (SearchActivity) test.startActivitySync(new Intent(test.getTargetContext(), SearchActivity.class)
                    .putExtra("keyword", "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("search window", () -> search.hasWindowFocus());
            android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
            heartbeat = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
            heartbeat.scheduleAtFixedRate(() -> {
                long sent = SystemClock.elapsedRealtime();
                mainHandler.post(() -> maxMainDelayMs.accumulateAndGet(SystemClock.elapsedRealtime() - sent, Math::max));
            }, 0, 100, TimeUnit.MILLISECONDS);
            if ("true".equals(args.getString("prewarm"))) main(() -> {
                com.fongmi.android.tv.webui.NativePlayerControls.prepare(search, () -> {});
                return null;
            });
            SystemClock.sleep(1500);
            launchStart = SystemClock.elapsedRealtime();
        }
        activity = (VideoActivity) test.startActivitySync(intent);
        if (launchStart != 0) result.putLong("activityIdleMs", SystemClock.elapsedRealtime() - launchStart);
        waitFor("native controls WebView", () -> {
            View view = activity.getWindow().getDecorView().findViewWithTag("native-player-controls");
            if (view instanceof WebView found) web = found;
            return web != null && web.getVisibility() == View.VISIBLE;
        });
        if (launchStart != 0) result.putLong("controlsReadyMs", SystemClock.elapsedRealtime() - launchStart);
        var method = PlaybackActivity.class.getDeclaredMethod("player");
        method.setAccessible(true);
        player = main(() -> (PlayerManager) method.invoke(activity));
        waitFor("actual video decoding", () -> player.isPlaying() && player.getDuration() >= 15000 && player.getVideoWidth() > 0);
        if ("true".equals(args.getString("preloadCheck"))) {
            int threads = main(() -> {
                var engineField = PlayerManager.class.getDeclaredField("engine");
                engineField.setAccessible(true);
                Object engine = engineField.get(player);
                var preloadField = engine.getClass().getDeclaredField("preload");
                preloadField.setAccessible(true);
                Object preload = preloadField.get(engine);
                var managerField = preload.getClass().getDeclaredField("manager");
                managerField.setAccessible(true);
                Object manager = managerField.get(preload);
                check(manager != null, "Enabled Exo disk preload manager missing");
                var optionsField = manager.getClass().getDeclaredField("options");
                optionsField.setAccessible(true);
                Object options = optionsField.get(manager);
                return options.getClass().getField("maxThreads").getInt(options);
            });
            check(threads == 2, "Disk preload manager did not receive the default thread limit");
            result.putInt("diskPreloadMaxThreads", threads);
        }
        if ("true".equals(args.getString("startupOnly"))) {
            result.putLong("playReadyMs", SystemClock.elapsedRealtime() - launchStart);
            result.putLong("maxMainQueueDelayMs", maxMainDelayMs.get());
            result.putString("result", "PASS");
            return;
        }
        if ("true".equals(args.getString("gestureOnly"))) {
            main(() -> { player.setSpeed(1.5f); return null; });
            js("window.dispatchEvent(new Event('native-player-hide'))");
            int[] area = main(() -> { int[] p = new int[2]; web.getLocationOnScreen(p); return new int[]{p[0], p[1], web.getWidth(), web.getHeight()}; });
            long down = SystemClock.uptimeMillis();
            float x = area[0] + area[2] * .12f, y = area[1] + area[3] * .35f;
            touch(MotionEvent.ACTION_DOWN, x, y, down);
            try {
                waitFor("long press switches to double speed", () -> Math.abs(player.getSpeed() - 2f) < .01);
                dom("Array.from(document.querySelectorAll('[role=status]')).some(e=>e.textContent.includes('2×') && getComputedStyle(e).backgroundColor==='rgba(0, 0, 0, 0)')");
                screenshot("long-press-transparent");
            } finally {
                touch(MotionEvent.ACTION_UP, x, y, down);
            }
            waitFor("release restores previous speed", () -> Math.abs(player.getSpeed() - 1.5f) < .01);
            dom("!Array.from(document.querySelectorAll('[role=status]')).some(e=>e.textContent.includes('2×'))");
            main(() -> {
                var bindingField = VideoActivity.class.getDeclaredField("mBinding");
                bindingField.setAccessible(true);
                Object binding = bindingField.get(activity);
                Object widget = binding.getClass().getField("widget").get(binding);
                TextView message = (TextView) widget.getClass().getField("message").get(widget);
                android.graphics.drawable.Drawable background = message.getBackground();
                activity.onSpeedUp();
                check(message.getBackground() == null && Math.abs(player.getSpeed() - 2f) < .01, "Native fallback speed hint has a background");
                activity.onSpeedEnd();
                check(message.getBackground() == background && Math.abs(player.getSpeed() - 1.5f) < .01, "Native fallback did not restore background or speed");
                activity.onSpeedUp();
                var end = VideoActivity.class.getDeclaredMethod("endWebGesture");
                end.setAccessible(true);
                end.invoke(activity);
                check(message.getVisibility() == View.GONE && message.getBackground() == background && Math.abs(player.getSpeed() - 1.5f) < .01,
                        "Stopping during a native long press left the speed hint visible");
                return null;
            });
            result.putString("result", "PASS");
            result.putString("scope", "Local CMS/MP4; real Android touch and React host, plus native fallback speed hint");
            return;
        }
        if ("true".equals(args.getString("drawerOnly"))) {
            click("全屏");
            dom("innerWidth>innerHeight");
            for (int i = 0; i < 3; i++) {
                result.putString("frames" + i, checkDrawerFrames());
                click("关闭选集");
                dom("!document.querySelector(\'[role=dialog]\')");
            }
            result.putString("result", "PASS");
            return;
        }
        checkVisibilityAndBuffering();
        if (remote) {
            click("暂停"); waitFor("remote video paused", () -> !player.isPlaying());
            screenshot("external-playback-2k");
            result.putString("result", "PASS");
            result.putString("scope", "First persisted real recommendation: source detail, stream resolution, native decoding and React pause; no guarantee for other external sources");
            return;
        }
        click("暂停");
        waitFor("React pauses native engine", () -> !player.isPlaying());
        checkBufferingSpeed("buffering-portrait-2k");
        screenshot("portrait-2k");
        click("播放"); waitFor("React plays native engine", player::isPlaying);
        click("暂停"); waitFor("paused before seek", () -> !player.isPlaying());
        seekWithTouch();
        click("播放倍速"); click("1.5×");
        waitFor("native speed 1.5", () -> Math.abs(player.getSpeed() - 1.5f) < .01);
        long pausedPosition = main(player::getPosition);
        String initialTitle = js("document.querySelector('.player-title').textContent");
        int staleEpisode = initialTitle.contains("第1集") ? 1 : 0;
        js("NativePlayer.postMessage(JSON.stringify({action:'speed',value:99}));NativePlayer.postMessage(JSON.stringify({action:'seek',value:-1000}));NativePlayer.postMessage(JSON.stringify({action:'episode',id:'episode:" + staleEpisode + "',revision:-1}))");
        SystemClock.sleep(600);
        check(main(() -> Math.abs(player.getSpeed() - 1.5f) < .01 && Math.abs(player.getPosition() - pausedPosition) < 500), "Invalid commands changed player state");
        dom("document.querySelector('.player-title').textContent===" + initialTitle);
        click("全屏");
        waitFor("native landscape", () -> activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
        waitFor("immersive bars hidden", () -> {
            WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(activity.getWindow().getDecorView());
            return insets != null && !insets.isVisible(WindowInsetsCompat.Type.statusBars()) && !insets.isVisible(WindowInsetsCompat.Type.navigationBars());
        });
        check(main(() -> activity.getWindow().getDecorView().getWidth()) == 3200, "2K landscape width must be 3200");
        screenshot("fullscreen-2k");
        checkBufferingSpeed("buffering-fullscreen-2k");
        checkDrawerFrames();
        dom("document.querySelector('[aria-label=\"播放线路与选集\"]')");
        dom("document.querySelectorAll('[aria-label^=\"切换到\"]').length>=2");
        screenshot("drawer-2k");
        String route = js("Array.from(document.querySelectorAll('[aria-label^=\"切换到\"]')).find(b=>b.getAttribute('aria-pressed')==='false' && !b.disabled).getAttribute('aria-label')");
        click(new JSONArray("[" + route + "]").getString(0));
        dom("Array.from(document.querySelectorAll('[aria-label^=\"切换到\"]')).find(b=>b.getAttribute('aria-label')===" + route + ")?.getAttribute('aria-pressed')==='true'");
        waitFor("line switch decodes", () -> player.isPlaying() && player.getVideoWidth() > 0);
        click("第3集");
        dom("document.querySelector('.player-title').textContent.includes('第3集')");
        waitFor("episode switch decodes", () -> player.isPlaying() && player.getVideoWidth() > 0);
        check(main(() -> activity.getResources().getConfiguration().orientation) == Configuration.ORIENTATION_LANDSCAPE, "Episode switch exited fullscreen");
        click("下一集");
        dom("document.querySelector('.player-title').textContent.includes('第4集')");
        click("上一集");
        dom("document.querySelector('.player-title').textContent.includes('第3集')");
        click("选集");
        test.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        dom("!document.querySelector('[aria-label=\"播放线路与选集\"]')");
        check(main(() -> activity.getResources().getConfiguration().orientation) == Configuration.ORIENTATION_LANDSCAPE, "Back closed fullscreen instead of drawer");
        click("退出全屏");
        waitFor("exit returns portrait", () -> activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT);
        click("播放设置");
        waitFor("native settings dialog", () -> activity.getSupportFragmentManager().getFragments().stream()
                .anyMatch(f -> f instanceof ControlDialog && f.getView() != null));
        main(() -> {
            View settings = activity.getSupportFragmentManager().getFragments().stream()
                    .filter(f -> f instanceof ControlDialog).findFirst().orElseThrow().getView();
            check(!settings.findViewById(R.id.track).isShown() && !settings.findViewById(R.id.other).isShown()
                    && !settings.findViewById(R.id.text).isShown() && !settings.findViewById(R.id.timer).isShown(), "Simplified settings exposed hidden groups");
            check(((TextView) settings.findViewById(R.id.opening)).getText().toString().startsWith("跳过片头")
                    && ((TextView) settings.findViewById(R.id.ending)).getText().toString().startsWith("跳过片尾"), "Skip controls have unclear labels");
            return null;
        });
        screenshot("native-settings-2k");
        test.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        checkSearchButton();
        checkMyPage();
        result.putString("result", "PASS");
        result.putString("scope", "Real VideoActivity/PlaybackService/native decoder + React controls with local CMS/video and paced HTTP traffic; search button submits against persisted real resource pool. Buffering state deliberately triggered for deterministic layout checks.");
        result.putString("checks", "touch toggle, idle auto-hide, single buffering overlay, real UID receive speed in portrait/fullscreen with controls shown/hidden, buffering stays centered with controls shown or hidden, native pause works while buffering, tap recalls all controls with fade, drawer animation has zero host scroll, search submit/empty input, decode, play/pause, touch seek, speed, invalid commands and stale revision rejected, landscape fullscreen, hidden bars, selected line, episodes, previous/next, drawer back, exit portrait, native settings");
        result.putString("resolution", "1440x3200@560dpi; fullscreen 3200x1440");
    }
    static void run(Instrumentation test, Bundle args) {
        NativeControlsProbe probe = new NativeControlsProbe(test);
        Bundle result = new Bundle();
        android.content.SharedPreferences preferences = com.github.catvod.utils.Prefers.getPrefers();
        boolean preloadCheck = "true".equals(args.getString("preloadCheck"));
        boolean hadEnabled = preferences.contains("preload");
        boolean enabled = preferences.getBoolean("preload", false);
        boolean hadThreads = preferences.contains("preload_threads");
        int threads = preferences.getInt("preload_threads", 1);
        if (preloadCheck) preferences.edit().putBoolean("preload", true).remove("preload_threads").commit();
        try { probe.run(args, result); }
        catch (Throwable error) {
            result.putString("result", "FAIL"); result.putString("error", error.toString());
            try {
                if (probe.activity != null) probe.screenshot("failure-2k");
                if (probe.player != null) result.putString("playerState", probe.main(() ->
                        "playing=" + probe.player.isPlaying() + ",position=" + probe.player.getPosition()
                                + ",duration=" + probe.player.getDuration() + ",width=" + probe.player.getVideoWidth()));
            } catch (Exception diagnostic) { result.putString("diagnosticError", diagnostic.getClass().getSimpleName()); }
        }
        finally {
            if (probe.heartbeat != null) probe.heartbeat.shutdownNow();
            if (probe.activity != null) try { probe.main(() -> { probe.activity.finish(); return null; }); } catch (Exception ignored) { }
            if (probe.previousConfig != null) probe.previousConfig.update();
            if (preloadCheck) {
                var editor = preferences.edit();
                if (hadEnabled) editor.putBoolean("preload", enabled); else editor.remove("preload");
                if (hadThreads) editor.putInt("preload_threads", threads); else editor.remove("preload_threads");
                editor.commit();
            }
            test.finish("PASS".equals(result.getString("result")) ? 0 : 1, result);
        }
    }
}
