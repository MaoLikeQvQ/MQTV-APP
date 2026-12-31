package com.fongmi.android.tv.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Deterministic fixture-based UI check; never install on the user's active device. */
final class PlaybackUiProbe {
    private final Instrumentation test;
    private final File output;

    private PlaybackUiProbe(Instrumentation test) {
        this.test = test;
        output = new File(test.getTargetContext().getExternalFilesDir(null), "playback-ui");
        output.mkdirs();
    }

    static void run(Instrumentation test, Bundle args) {
        Bundle result = new Bundle();
        try {
            new PlaybackUiProbe(test).check(args.getString("uiConfig"));
            result.putString("uiResult", "PASS: direct entry, simple switch, persistent back/fullscreen, cross-source ID, episode selection and playback rotation");
        } catch (Throwable e) {
            result.putString("uiResult", "FAIL: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        test.finish(0, result);
    }

    private void waitFor(String label, BooleanSupplier condition) {
        long end = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < end) {
            boolean[] ready = {false};
            test.runOnMainSync(() -> ready[0] = condition.getAsBoolean());
            if (ready[0]) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Timed out: " + label);
    }

    private void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private String text(Activity activity, int id) {
        return ((TextView) activity.findViewById(id)).getText().toString();
    }

    private void anonymous(View view) {
        if (!view.isShown()) return;
        if (view instanceof TextView label) {
            String value = label.getText().toString();
            for (String forbidden : new String[]{"暴风", "量子", "fixture_alpha", "fixture_beta", "http://", "https://"}) {
                require(!value.contains(forbidden), "Provider exposed in UI: " + forbidden);
            }
        }
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) anonymous(group.getChildAt(i));
    }

    private void screenshot(String name) throws Exception {
        test.waitForIdleSync();
        SystemClock.sleep(250);
        Bitmap bitmap = test.getUiAutomation().takeScreenshot();
        require(bitmap != null, "Screenshot unavailable");
        try (FileOutputStream stream = new FileOutputStream(new File(output, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
        bitmap.recycle();
    }

    private void check(String url) throws Exception {
        CountDownLatch loaded = new CountDownLatch(1);
        boolean[] ok = {false};
        VodConfig.load(Config.create(0, url), new Callback() {
            @Override public void success() { ok[0] = true; loaded.countDown(); }
            @Override public void error(String message) { loaded.countDown(); }
        });
        require(loaded.await(15, TimeUnit.SECONDS) && ok[0], "Fixture configuration failed");
        Intent searchIntent = new Intent(test.getTargetContext(), SearchActivity.class)
                .putExtra("keyword", "播放页交互测试").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        SearchActivity search = (SearchActivity) test.startActivitySync(searchIntent);
        test.runOnMainSync(() -> search.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        waitFor("search results", () -> {
            RecyclerView recycler = search.findViewById(R.id.recycler);
            View progress = search.findViewById(R.id.searchProgress);
            return recycler != null && recycler.getAdapter() != null && recycler.getAdapter().getItemCount() == 1
                    && progress != null && !progress.isShown() && recycler.findViewHolderForAdapterPosition(0) != null;
        });
        test.runOnMainSync(() -> {
            require(search.findViewById(R.id.home).isShown() && search.findViewById(R.id.home).getLeft() < search.findViewById(R.id.submit).getLeft(), "Search home button must be top-left");
            anonymous(search.getWindow().getDecorView());
        });
        screenshot("search");
        Instrumentation.ActivityMonitor monitor = test.addMonitor(VideoActivity.class.getName(), null, false);
        test.runOnMainSync(() -> ((RecyclerView) search.findViewById(R.id.recycler)).findViewHolderForAdapterPosition(0).itemView.performClick());
        VideoActivity video = (VideoActivity) monitor.waitForActivityWithTimeout(10000);
        require(video != null, "Search click did not enter playback directly");
        waitFor("initial playback lines", () -> ((RecyclerView) video.findViewById(R.id.quick)).getAdapter().getItemCount() == 2
                && video.findViewById(R.id.switchPlay).isShown()
                && !text(video, R.id.episode_count).equals("选集 · 0"));
        test.runOnMainSync(() -> anonymous(video.getWindow().getDecorView()));
        screenshot("portrait");
        String[] initial = new String[3];
        test.runOnMainSync(() -> {
            initial[0] = text(video, R.id.episode_count);
            initial[1] = video.getVodKey();
            initial[2] = video.getVodId();
        });
        test.runOnMainSync(() -> {
            require(video.findViewById(R.id.playbackBack).isShown(), "Persistent back button hidden");
            require(video.findViewById(R.id.quick).isShown(), "Missing available playback routes");
            require(!video.findViewById(R.id.flag).isShown(), "Group choices visible");
            video.findViewById(R.id.switchPlay).performClick();
        });
        waitFor("cross-source detail", () -> !video.getVodKey().equals(initial[1]) && !video.getVodId().equals(initial[2])
                && !text(video, R.id.episode_count).equals(initial[0]) && !text(video, R.id.episode_count).equals("选集 · 0"));
        test.runOnMainSync(() -> anonymous(video.getWindow().getDecorView()));
        screenshot("line-two");
        waitFor("episode button", () -> ((RecyclerView) video.findViewById(R.id.episode)).findViewHolderForAdapterPosition(1) != null);
        test.runOnMainSync(() -> ((RecyclerView) video.findViewById(R.id.episode)).findViewHolderForAdapterPosition(1).itemView.performClick());
        waitFor("episode selected", () -> ((RecyclerView) video.findViewById(R.id.episode))
                .findViewHolderForAdapterPosition(1).itemView.isSelected());
        test.runOnMainSync(() -> {
            if (!video.findViewById(R.id.fullscreen).isShown()) video.onSingleTap();
            require(video.findViewById(R.id.fullscreen).isShown(), "Fullscreen button hidden in controls");
            require("全屏".contentEquals(video.findViewById(R.id.fullscreen).getContentDescription()), "Missing enter fullscreen label");
            video.findViewById(R.id.fullscreen).performClick();
        });
        waitFor("fullscreen toolbar hidden", () -> !video.findViewById(R.id.playbackToolbar).isShown());
        test.runOnMainSync(() -> {
            if (!video.findViewById(R.id.fullscreen).isShown()) video.onSingleTap();
            require(video.findViewById(R.id.fullscreen).isShown(), "Exit fullscreen button hidden in controls");
            require("退出全屏".contentEquals(video.findViewById(R.id.fullscreen).getContentDescription()), "Missing exit fullscreen label");
            video.findViewById(R.id.fullscreen).performClick();
        });
        waitFor("back button restored", () -> video.findViewById(R.id.playbackBack).isShown());
        test.runOnMainSync(() -> video.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
        waitFor("wide side panel", () -> video.findViewById(R.id.swipeLayout).getLeft() > video.findViewById(R.id.video).getLeft()
                && video.findViewById(R.id.swipeLayout).getTop() <= video.findViewById(R.id.video).getTop());
        test.runOnMainSync(() -> anonymous(video.getWindow().getDecorView()));
        screenshot("landscape");
        test.runOnMainSync(() -> video.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        waitFor("portrait restored", () -> video.findViewById(R.id.swipeLayout).getTop() >= video.findViewById(R.id.video).getBottom());
        test.runOnMainSync(video::finish);
    }
}
