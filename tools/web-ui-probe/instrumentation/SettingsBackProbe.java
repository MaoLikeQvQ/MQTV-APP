package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;

import androidx.fragment.app.Fragment;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.fragment.SettingFragment;
import com.fongmi.android.tv.ui.fragment.SettingPlayerFragment;
import com.fongmi.android.tv.ui.fragment.SettingPreloadFragment;
import com.google.android.material.appbar.MaterialToolbar;

import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Checks the real settings screens and their toolbar navigation callbacks. */
final class SettingsBackProbe {
    private static <T> T main(Instrumentation test, Callable<T> action) {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        test.runOnMainSync(() -> { try { value.set(action.call()); } catch (Throwable e) { error.set(e); } });
        if (error.get() != null) throw new IllegalStateException(error.get());
        return value.get();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static Fragment current(HomeActivity home) {
        return home.getSupportFragmentManager().getPrimaryNavigationFragment();
    }

    private static MaterialToolbar toolbar(View root) {
        if (root instanceof MaterialToolbar toolbar) return toolbar;
        if (root instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            MaterialToolbar found = toolbar(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void waitForPage(Instrumentation test, HomeActivity home, java.lang.Class<?> page) {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(test, () -> page.isInstance(current(home)) && current(home).isVisible()
                    && current(home).requireView().getWidth() > 0)) return;
            SystemClock.sleep(50);
        }
        throw new AssertionError("Page not visible: " + page.getSimpleName());
    }

    private static void clickBack(Instrumentation test, HomeActivity home) {
        // Fragment transitions last 220ms; allow them to settle before injecting a touch.
        SystemClock.sleep(300);
        int[] point = main(test, () -> {
            MaterialToolbar bar = toolbar(current(home).requireView());
            check(bar != null && bar.getNavigationIcon() != null, "Settings toolbar is missing its back icon");
            check(bar.getNavigationContentDescription() != null, "Back icon has no accessibility description");
            for (int i = 0; i < bar.getChildCount(); i++) {
                View child = bar.getChildAt(i);
                if (child instanceof ImageButton && child.isShown() && child.getWidth() > 0 && child.getHeight() > 0) {
                    int[] p = new int[2];
                    child.getLocationOnScreen(p);
                    return new int[]{p[0] + child.getWidth() / 2, p[1] + child.getHeight() / 2};
                }
            }
            throw new AssertionError("Back icon is not visible");
        });
        long down = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point[0], point[1], 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try { check(test.getUiAutomation().injectInputEvent(event, true), "Back touch injection failed"); }
            finally { event.recycle(); }
        }
    }

    static void run(Instrumentation test, Bundle args) {
        Bundle result = new Bundle();
        HomeActivity home = null;
        try {
            String fixture = args.getString("fixtureConfig");
            check(fixture != null && fixture.startsWith("http://127.0.0.1:"), "An isolated loopback fixture is required");
            String json;
            try (var stream = new java.net.URL(fixture).openStream()) {
                json = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            Config config = Config.find(ResourceUpdates.URL, "settings test", 0);
            config.setJson(json);
            config.save();
            SearchSources.ensureLoaded();
            SearchSources.register(ResourceUpdates.URL, json, false);
            // Keep the isolated fixture fresh under the fixed weekly update policy.
            com.github.catvod.utils.Prefers.put("resource_pool_update_success", System.currentTimeMillis());
            home = (HomeActivity) test.startActivitySync(new Intent(test.getTargetContext(), HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            HomeActivity activity = home;
            var ready = HomeActivity.class.getDeclaredField("homeReady");
            ready.setAccessible(true);
            long deadline = SystemClock.elapsedRealtime() + 45000;
            while (!main(test, () -> ready.getBoolean(activity)) && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100);
            check(main(test, () -> ready.getBoolean(activity)), "Home did not finish initialization");
            main(test, () -> { activity.change(6); return null; });
            waitForPage(test, activity, SettingFragment.class);
            check(main(test, () -> current(activity).requireView().findViewById(R.id.player).performClick()), "Playback settings did not open");
            waitForPage(test, activity, SettingPlayerFragment.class);
            clickBack(test, activity);
            waitForPage(test, activity, SettingFragment.class);
            check(main(test, () -> current(activity).requireView().findViewById(R.id.player).performClick()), "Playback settings did not reopen");
            waitForPage(test, activity, SettingPlayerFragment.class);
            check(main(test, () -> current(activity).requireView().findViewById(R.id.preload).performClick()), "Preload settings did not open");
            waitForPage(test, activity, SettingPreloadFragment.class);
            clickBack(test, activity);
            waitForPage(test, activity, SettingPlayerFragment.class);
            result.putString("result", "PASS");
            result.putString("checks", "visible accessible back icons: playback settings to settings; preload to playback settings");
        } catch (Throwable error) {
            result.putString("result", "FAIL");
            result.putString("error", error.toString());
        } finally {
            if (home != null) {
                HomeActivity activity = home;
                main(test, () -> { activity.finish(); return null; });
            }
            test.finish("PASS".equals(result.getString("result")) ? 0 : 1, result);
        }
    }
}
