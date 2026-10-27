package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.webkit.WebView;

import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.ui.dialog.ReactUpdateDialog;

import java.lang.reflect.Field;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Exercises the production React update dialog and its narrowly scoped native bridge. */
final class UpdatePromptProbe {
    private static void screenshot(Instrumentation test, String name) throws Exception {
        // DOM assertions can complete before the WebView compositor presents its frame.
        SystemClock.sleep(1200);
        java.io.File directory = new java.io.File(test.getTargetContext().getExternalFilesDir(null), "update-prompt");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("Cannot create screenshot directory");
        android.graphics.Bitmap bitmap = test.getUiAutomation().takeScreenshot();
        check(bitmap != null, "Screenshot unavailable");
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(new java.io.File(directory, name + ".png"))) {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output), "Screenshot failed");
        } finally { bitmap.recycle(); }
    }
    private static <T> T main(Instrumentation test, Callable<T> action) throws Exception {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        test.runOnMainSync(() -> { try { value.set(action.call()); } catch (Throwable caught) { error.set(caught); } });
        if (error.get() != null) throw new IllegalStateException(error.get());
        return value.get();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static String evaluate(Instrumentation test, WebView webView, String script) throws Exception {
        AtomicReference<String> result = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        main(test, () -> {
            webView.evaluateJavascript(script, value -> { result.set(value); done.countDown(); });
            return null;
        });
        check(done.await(5, TimeUnit.SECONDS), "WebView JavaScript did not return");
        return result.get();
    }

    private static void waitFor(Instrumentation test, String label, Callable<Boolean> condition) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 20000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(test, condition)) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Timeout: " + label);
    }

    private static void waitForDom(Instrumentation test, WebView webView, String label, String script) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 20000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if ("true".equals(evaluate(test, webView, script))) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Timeout: " + label);
    }

    private static void click(Instrumentation test, WebView webView, String label) throws Exception {
        String script = "[...document.querySelectorAll('button')].find(node => node.textContent.trim() === "
                + org.json.JSONObject.quote(label) + ")?.click()";
        evaluate(test, webView, script);
    }

    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        UpdatePromptProbeActivity activity = null;
        try {
            activity = (UpdatePromptProbeActivity) test.startActivitySync(new Intent(test.getTargetContext(), UpdatePromptProbeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            AtomicInteger confirms = new AtomicInteger();
            AtomicInteger cancels = new AtomicInteger();
            AtomicInteger fallbacks = new AtomicInteger();
            UpdateListener listener = new UpdateListener() {
                @Override public void onConfirm(View view) { confirms.incrementAndGet(); }
                @Override public void onCancel(View view) { cancels.incrementAndGet(); }
            };
            UpdatePromptProbeActivity targetActivity = activity;
            ReactUpdateDialog prompt = main(test, () -> ReactUpdateDialog.create()
                    .versions("6.0.1", BuildConfig.VERSION_NAME)
                    .notes("修复播放稳定性")
                    .initialState(new Updater.State(false, 0, false))
                    .listener(listener)
                    .fallback(fallbacks::incrementAndGet)
                    .show(targetActivity));
            main(test, () -> { targetActivity.getSupportFragmentManager().executePendingTransactions(); return null; });
            WebView webView = (WebView) field(prompt, "view");
            waitFor(test, "React update dialog ready", prompt::isReady);
            check(evaluate(test, webView, "document.body.innerText.includes('发现新版本') && document.body.innerText.includes('修复播放稳定性')")
                    .equals("true"), "Update title and release notes did not render");
            check(evaluate(test, webView, "document.body.innerText.includes('6.0.1') && document.body.innerText.includes('6.0.2')")
                    .equals("true"), "Version fields did not render");
            screenshot(test, "available");

            click(test, webView, "立即更新");
            click(test, webView, "立即更新");
            waitFor(test, "one confirm callback", () -> confirms.get() == 1);
            SystemClock.sleep(300);
            check(confirms.get() == 1, "Repeated confirm enqueued more than one native action");
            click(test, webView, "稍后");
            waitFor(test, "one cancel callback", () -> cancels.get() == 1);

            main(test, () -> { prompt.setProgress(45); return null; });
            waitForDom(test, webView, "download progress updated", "document.body.innerText.includes('45%')");
            screenshot(test, "downloading");
            main(test, () -> { prompt.setProgress(-1); return null; });
            waitForDom(test, webView, "indeterminate progress updated",
                    "document.querySelector('[role=progressbar]')?.getAttribute('aria-valuenow') === null");

            androidx.fragment.app.Fragment.SavedState saved = main(test, () ->
                    targetActivity.getSupportFragmentManager().saveFragmentInstanceState(prompt));
            main(test, () -> { prompt.dismissNow(); return null; });
            ReactUpdateDialog restored = main(test, () -> {
                ReactUpdateDialog next = ReactUpdateDialog.create().listener(listener).fallback(fallbacks::incrementAndGet);
                next.setInitialSavedState(saved);
                next.show(targetActivity);
                targetActivity.getSupportFragmentManager().executePendingTransactions();
                return next;
            });
            waitFor(test, "restored React update dialog ready", restored::isReady);
            WebView restoredView = (WebView) field(restored, "view");
            waitForDom(test, restoredView, "restored versions and download state",
                    "document.body.innerText.includes('6.0.2') && document.body.innerText.includes('修复播放稳定性') && document.querySelector('[role=progressbar]')?.getAttribute('aria-valuenow') === null");
            main(test, () -> { restoredView.loadUrl("https://appassets.androidplatform.net/webui/missing-update.html"); return null; });
            waitFor(test, "native fallback callback", () -> fallbacks.get() == 1);
            result.putString("result", "PASS");
            result.putString("checks", "production React prompt title, versions, notes, confirm-once, cancel, progress, saved-state restore, failed main-frame fallback callback");
        } catch (Throwable error) {
            result.putString("result", "FAIL");
            result.putString("error", error.toString());
        } finally {
            if (activity != null) {
                UpdatePromptProbeActivity target = activity;
                try { main(test, () -> { target.finish(); return null; }); } catch (Exception cleanup) { result.putString("cleanupError", cleanup.toString()); }
            }
            test.finish("PASS".equals(result.getString("result")) ? 0 : 1, result);
        }
    }
}
