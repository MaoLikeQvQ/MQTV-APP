package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;

import androidx.media3.common.Player;

import org.json.JSONObject;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.io.File;
import java.io.FileOutputStream;
import android.graphics.Bitmap;

/** Requires real playable media. Missing video or a blank React page must fail, never skip to PASS. */
public final class WebUiProbe extends Instrumentation {
    private Bundle arguments;
    private WebUiProbeActivity host;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); this.arguments = arguments; start(); }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private <T> T main(Callable<T> action) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> { try { result.set(action.call()); } catch (Throwable caught) { error.set(caught); } });
        if (error.get() != null) throw new IllegalStateException(error.get());
        return result.get();
    }
    private void waitFor(String label, Callable<Boolean> condition) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 20000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(condition)) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Timeout: " + label);
    }
    private void ratio() throws Exception {
        waitFor("16:9 video measured", () -> host.video().getHeight() > 0
                && Math.abs(host.video().getWidth() / (double) host.video().getHeight() - 16d / 9d) < .02);
    }
    private void rotate(int requested, int expected) throws Exception {
        main(() -> { host.setRequestedOrientation(requested); return null; });
        waitFor("rotation", () -> host.getResources().getConfiguration().orientation == expected);
        ratio();
    }
    private void touch(int action, float x, float y, long down) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { check(getUiAutomation().injectInputEvent(event, true), "Touch injection failed"); }
        finally { event.recycle(); }
    }
    private void dragTimeBar() throws Exception {
        View bar = main(() -> host.playerView().findViewById(androidx.media3.ui.R.id.exo_progress));
        check(bar != null, "Timebar missing");
        int[] bounds = main(() -> {
            int[] point = new int[2]; bar.getLocationOnScreen(point);
            return new int[]{point[0], point[1], bar.getWidth(), bar.getHeight()};
        });
        check(bounds[2] > 0 && bounds[3] > 0, "Timebar invisible/unmeasured");
        long down = SystemClock.uptimeMillis();
        float y = bounds[1] + bounds[3] / 2f;
        touch(MotionEvent.ACTION_DOWN, bounds[0] + bounds[2] * .2f, y, down);
        touch(MotionEvent.ACTION_MOVE, bounds[0] + bounds[2] * .65f, y, down);
        touch(MotionEvent.ACTION_UP, bounds[0] + bounds[2] * .65f, y, down);
        waitFor("seek via visible timebar", () -> host.player().getCurrentPosition() > host.player().getDuration() * .4);
    }
    private String js(String script) throws Exception {
        AtomicReference<String> result = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        main(() -> { host.webView().evaluateJavascript(script, value -> { result.set(value); done.countDown(); }); return null; });
        check(done.await(5, TimeUnit.SECONDS), "WebView JavaScript timed out");
        return result.get();
    }
    private void dom(String expression) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if ("true".equals(js("Boolean(" + expression + ")"))) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("WebView DOM condition failed: " + expression);
    }
    private void click(String label) throws Exception {
        String quoted = JSONObject.quote(label);
        dom("Array.from(document.querySelectorAll('button')).some(b=>b.getAttribute('aria-label')===" + quoted + " || b.textContent.trim()===" + quoted + ")");
        js("Array.from(document.querySelectorAll('button')).find(b=>b.getAttribute('aria-label')===" + quoted + " || b.textContent.trim()===" + quoted + ").click()");
        SystemClock.sleep(150);
    }
    private void screenshot(String name) throws Exception {
        SystemClock.sleep(350);
        File directory = new File(getTargetContext().getExternalFilesDir(null), "webui-probe");
        check(directory.exists() || directory.mkdirs(), "Cannot create screenshot directory");
        Bitmap bitmap = getUiAutomation().takeScreenshot();
        check(bitmap != null, "Screenshot unavailable");
        try (FileOutputStream stream = new FileOutputStream(new File(directory, name + ".png"))) {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream), "Cannot save screenshot");
        } finally { bitmap.recycle(); }
    }
    private void preview(Bundle result) throws Exception {
        host = (WebUiProbeActivity) startActivitySync(new Intent(getTargetContext(), WebUiProbeActivity.class)
                .putExtra("previewOnly", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitFor("React preview page loaded", host::isPageReady);
        dom("document.querySelector('[aria-label=\"查看 夏目友人帐\"]')");
        dom("Array.from(document.images).some(i=>i.complete && i.naturalWidth>0)");
        screenshot("react-home");
        click("最近"); click("收藏"); click("我的"); click("设置");
        dom("document.body.textContent.includes('播放与显示')");
        click("返回"); click("首页"); click("查看 夏目友人帐");
        dom("document.querySelector('.player-artwork')?.naturalWidth>0");
        click("预览播放状态"); dom("document.querySelector('[aria-label=\"预览暂停状态\"]')");
        click("预览下一集"); dom("document.querySelector('.player-title').textContent.includes('第2集')");
        screenshot("react-detail");
        click("全屏预览");
        dom("document.querySelector('[aria-label=\"播放器全屏样式预览\"]')");
        click("预览选集");
        dom("document.querySelector('[aria-label=\"全屏选集\"]')");
        click("切换到量子资源线路1");
        dom("document.querySelector('[aria-label=\"切换到量子资源线路1\"]').getAttribute('aria-pressed')==='true'");
        screenshot("react-rotated-drawer");
        main(() -> { host.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
        waitFor("preview landscape", () -> host.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
        screenshot("react-landscape-drawer");
        click("第3集");
        dom("!document.querySelector('[aria-label=\"全屏选集\"]') && document.querySelector('.player-title').textContent.includes('第3集')");
        click("预览播放倍速"); click("1.5×");
        dom("document.querySelector('[aria-label=\"预览播放倍速\"]').textContent.includes('1.5×')");
        click("退出全屏预览");
        dom("!document.querySelector('[aria-label=\"播放器全屏样式预览\"]')");
        result.putString("result", "PASS");
        result.putString("scope", "React local fixtures in Android WebView: navigation, local images, controls, fullscreen drawer, source and episode selection, speed, exit; no native playback bridge");
        result.putBoolean("nativeSystemBarsHiddenByReact", false);
        result.putBoolean("nativeBackHandledByReact", false);
    }
    @Override public void onStart() {
        if ("true".equals(arguments.getString("updatePrompt"))) { UpdatePromptProbe.run(this); return; }
        if ("true".equals(arguments.getString("settingsBack"))) { SettingsBackProbe.run(this, arguments); return; }
        if ("true".equals(arguments.getString("searchPlaybackDemo"))) { SearchPlaybackDemoProbe.run(this); return; }
        if ("true".equals(arguments.getString("homeStartup"))) { HomeStartupProbe.run(this); return; }
        if ("true".equals(arguments.getString("nativeControls"))) { NativeControlsProbe.run(this, arguments); return; }
        Bundle result = new Bundle();
        try {
            if ("true".equals(arguments.getString("previewOnly"))) { preview(result); return; }
            String media = arguments.getString("mediaUri");
            check(media != null && !media.isBlank(), "mediaUri is required; use a local playable video >= 15 seconds");
            host = (WebUiProbeActivity) startActivitySync(new Intent(getTargetContext(), WebUiProbeActivity.class)
                    .putExtra("mediaUri", media).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("native video ready", () -> host.player().getPlaybackState() == Player.STATE_READY
                    && host.player().getDuration() >= 15000 && host.player().getVideoSize().width > 0);
            waitFor("React page loaded", host::isPageReady);
            AtomicReference<String> dom = new AtomicReference<>();
            CountDownLatch domReady = new CountDownLatch(1);
            main(() -> {
                host.webView().evaluateJavascript("Boolean(document.querySelector('.detail-info h1'))", value -> { dom.set(value); domReady.countDown(); });
                return null;
            });
            check(domReady.await(5, TimeUnit.SECONDS), "WebView JavaScript did not return");
            dom("document.querySelector('.detail-info h1')");
            Object player = main(host::player);
            Object webView = main(host::webView);
            ratio();
            JSONObject environment = main(() -> host.environment().snapshot(host, "auto", 840, 480));
            check(environment.getInt("contentWidthCssPx") == 840, "CSS width must not be converted from dp");
            result.putString("environment", environment.toString());
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE);
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT);
            main(() -> { host.setFullscreen(true); return null; });
            waitFor("fullscreen controls", () -> host.isFullscreen() && host.playerView().isControllerFullyVisible());
            check(main(() -> host.webView().getParent() == null), "WebView must not cover fullscreen video");
            main(() -> {
                host.player().play();
                host.playerView().findViewById(androidx.media3.ui.R.id.exo_play_pause).performClick();
                return null;
            });
            waitFor("pause control", () -> !host.player().getPlayWhenReady());
            main(() -> { host.playerView().showController(); return null; });
            dragTimeBar();
            main(() -> { host.playerView().hideController(); return null; });
            int[] center = main(() -> {
                int[] point = new int[2]; host.playerView().getLocationOnScreen(point);
                return new int[]{point[0] + host.playerView().getWidth() / 2, point[1] + host.playerView().getHeight() / 3};
            });
            long down = SystemClock.uptimeMillis();
            touch(MotionEvent.ACTION_DOWN, center[0], center[1], down);
            touch(MotionEvent.ACTION_UP, center[0], center[1], down);
            waitFor("tap recalls fullscreen controls", () -> host.playerView().isControllerFullyVisible());
            main(() -> { host.onBackPressed(); return null; });
            ratio();
            check(main(() -> !host.isFullscreen() && host.player() == player && host.webView() == webView
                    && host.webView().getParent() != null), "Same native player and WebView must reattach after back");
            if (Build.VERSION.SDK_INT >= 26 && WebView.getCurrentWebViewPackage() != null) {
                result.putString("webview", WebView.getCurrentWebViewPackage().versionName);
            }
            result.putString("scope", "M0 fixture video only; not source-engine/VideoActivity/MPV acceptance");
            result.putString("result", "PASS");
        } catch (Throwable error) {
            result.putString("result", "FAIL");
            result.putString("error", error.toString());
        } finally {
            if (host != null) try { main(() -> { host.finish(); return null; }); }
            catch (Exception cleanup) { result.putString("cleanupError", cleanup.toString()); }
            finish("PASS".equals(result.getString("result")) ? 0 : 1, result);
        }
    }
}
