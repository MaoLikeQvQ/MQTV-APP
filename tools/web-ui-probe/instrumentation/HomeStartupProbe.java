package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager.widget.ViewPager;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.MobileHomeFeed;
import com.fongmi.android.tv.ui.activity.HomeActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Cold-process UI regression using already persisted real resource selections. */
final class HomeStartupProbe {
    private static <T> T main(Instrumentation test, Callable<T> action) {
        AtomicReference<T> value = new AtomicReference<>();
        test.runOnMainSync(() -> {
            try { value.set(action.call()); }
            catch (Exception error) { throw new IllegalStateException(error); }
        });
        return value.get();
    }

    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        HomeActivity activity = null;
        try {
            if (!MobileHomeFeed.initialized()) throw new AssertionError("Initialize real home resources before running this warm-data/cold-process probe");
            activity = (HomeActivity) test.startActivitySync(new Intent(test.getTargetContext(), HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            HomeActivity home = activity;
            ViewPager pager = null;
            RecyclerView videos = null;
            long deadline = SystemClock.elapsedRealtime() + 12000;
            while (SystemClock.elapsedRealtime() < deadline) {
                if (main(test, () -> home.findViewById(R.id.initialization).getVisibility() == View.VISIBLE))
                    throw new AssertionError("Returning user saw initialization overlay");
                RecyclerView candidate = main(test, () -> home.findViewById(R.id.recycler));
                if (candidate != null && main(test, () -> candidate.getAdapter() != null && candidate.getAdapter().getItemCount() > 0)) {
                    videos = candidate;
                    pager = main(test, () -> home.findViewById(R.id.pager));
                    break;
                }
                SystemClock.sleep(16);
            }
            if (videos == null || pager == null) throw new AssertionError("Persisted home did not render");
            RecyclerView stableVideos = videos;
            ViewPager stablePager = pager;
            Object adapter = main(test, stablePager::getAdapter);
            int initialCount = main(test, () -> stableVideos.getAdapter().getItemCount());
            deadline = SystemClock.elapsedRealtime() + 8000;
            int samples = 0;
            while (SystemClock.elapsedRealtime() < deadline) {
                boolean stable = main(test, () -> home.findViewById(R.id.initialization).getVisibility() != View.VISIBLE
                        && home.findViewById(R.id.pager) == stablePager && stablePager.getAdapter() == adapter
                        && home.findViewById(R.id.recycler) == stableVideos
                        && stableVideos.getAdapter().getItemCount() >= initialCount);
                if (!stable) throw new AssertionError("Home pager/list was rebuilt or cleared after cached data rendered");
                samples++;
                SystemClock.sleep(16);
            }
            File directory = new File(test.getTargetContext().getExternalFilesDir(null), "home-startup");
            if (!directory.exists() && !directory.mkdirs()) throw new AssertionError("Cannot create evidence directory");
            Bitmap bitmap = test.getUiAutomation().takeScreenshot();
            if (bitmap == null) throw new AssertionError("No screenshot");
            try (FileOutputStream stream = new FileOutputStream(new File(directory, "home-return-2k.png"))) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
            } finally { bitmap.recycle(); }
            result.putString("result", "PASS");
            result.putInt("stableSamples", samples);
            result.putInt("initialVideoCount", initialCount);
            result.putString("checks", "persisted resources, no initialization overlay, same pager and list after first cached render for eight seconds");
        } catch (Throwable error) {
            result.putString("result", "FAIL");
            result.putString("error", error.toString());
        } finally {
            if (activity != null) {
                HomeActivity home = activity;
                main(test, () -> { home.finish(); return null; });
            }
            test.finish("PASS".equals(result.getString("result")) ? 0 : 1, result);
        }
    }
}
