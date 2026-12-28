package com.fongmi.android.tv.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.facebook.react.ReactRootView;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.api.netdisk.NativeQuarkChecks;
import com.fongmi.android.tv.webui.NativeAppActivity;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

/** Checks the installed React Native surface in a foreground window on an isolated test device. */
public final class NativeAppProbe extends Instrumentation {
    private Bundle args;

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        this.args = args == null ? Bundle.EMPTY : args;
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            if ("true".equals(args.getString("quarkOnly"))) {
                result.putAll(NativeQuarkChecks.run(args));
            } else {
                if (args.containsKey("fixtureConfig") || args.containsKey("playback")
                        || args.containsKey("playbackStartupOnly") || args.containsKey("quarkAuthUiOnly")) {
                    throw new IllegalArgumentException("Retired page probe. Use SubscriptionProbe for local fixtures and playback, or quarkOnly for authorization checks.");
                }
                checkStartup(result);
            }
            result.putString("result", "PASS");
            status = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("result", "FAIL");
            result.putString("error", error.toString());
        } finally {
            finish(status, result);
        }
    }

    private void checkStartup(Bundle result) {
        String expected = args.getString("expectedText", "首页").trim();
        if (expected.isEmpty()) throw new IllegalArgumentException("expectedText must not be empty");
        Intent launch = new Intent(getTargetContext(), NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        NativeAppActivity host = (NativeAppActivity) startActivitySync(launch);
        try {
            AtomicReference<String> failure = new AtomicReference<>();
            long deadline = SystemClock.elapsedRealtime() + 45_000;
            do {
                runOnMainSync(() -> failure.set(inspect(host, expected, result)));
                if (failure.get() == null) return;
                SystemClock.sleep(150);
            } while (SystemClock.elapsedRealtime() < deadline);
            throw new AssertionError(failure.get());
        } finally {
            runOnMainSync(host::finish);
        }
    }

    // Read the actual laid-out content, not just the container that exists before JS has loaded.
    private static String inspect(NativeAppActivity host, String expected, Bundle result) {
        View decor = host.getWindow().getDecorView();
        ReactRootView surface = findSurface(decor);
        if (surface == null || !surface.isShown() || surface.getChildCount() == 0)
            return "React Native surface missing or empty";
        if (!surface.hasWindowFocus()) return "App obscured by another window. Grant test permissions before launch.";
        if (!containsVisibleText(surface, expected)) return "Expected text not visible inside React Native surface";

        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(decor);
        if (insets == null) return "No root window insets";
        var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        Rect window = screenBounds(decor);
        Rect safe = new Rect(window.left + bars.left, window.top + bars.top,
                window.right - bars.right, window.bottom - bars.bottom);
        Rect content = screenBounds(surface);
        if (content.isEmpty() || !safe.contains(content))
            return "React Native content " + content + " extends outside the safe area " + safe;

        int mode = host.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK;
        boolean tv = "leanback".equals(BuildConfig.FLAVOR) || mode == Configuration.UI_MODE_TYPE_TELEVISION;
        boolean statusVisible = insets.isVisible(WindowInsetsCompat.Type.statusBars());
        if (!tv && !statusVisible) return "Status bar hidden on ordinary mobile page";
        result.putString("checks", "React Native startup, visible content, system bars and display cutout");
        result.putString("contentBounds", content.toShortString());
        result.putString("safeBounds", safe.toShortString());
        result.putBoolean("statusBarVisible", statusVisible);
        return null;
    }

    private static Rect screenBounds(View view) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return new Rect(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
    }

    private static ReactRootView findSurface(View view) {
        if (view instanceof ReactRootView root) return root;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                ReactRootView child = findSurface(group.getChildAt(i));
                if (child != null) return child;
            }
        }
        return null;
    }

    private static boolean containsVisibleText(View root, String expected) {
        ArrayList<View> matches = new ArrayList<>();
        root.findViewsWithText(matches, expected, View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        Rect bounds = new Rect();
        for (View view : matches) {
            if (view.isShown() && view.getAlpha() > 0 && view.getGlobalVisibleRect(bounds)) return true;
        }
        return false;
    }
}
