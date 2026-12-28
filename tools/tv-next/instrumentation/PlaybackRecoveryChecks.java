package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.player.engine.PlayerEngine;
import com.fongmi.android.tv.player.engine.PlayerEngineFactory;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.ui.activity.PlaybackActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;

import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Inject only the error event. The activity, player, decoding and progress checks are real. */
final class PlaybackRecoveryChecks {
    private final Instrumentation test;
    private final Bundle report;

    PlaybackRecoveryChecks(Instrumentation test, Bundle report) {
        this.test = test;
        this.report = report;
    }

    private <T> T main(Callable<T> task) throws Exception {
        FutureTask<T> action = new FutureTask<>(task);
        new Handler(Looper.getMainLooper()).post(action);
        try {
            return action.get(12, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException stalled) {
            action.cancel(false);
            StringBuilder trace = new StringBuilder();
            for (StackTraceElement frame : Looper.getMainLooper().getThread().getStackTrace()) {
                trace.append("\n").append(frame);
                if (trace.length() > 1800) break;
            }
            android.util.Log.e("RecoveryProbe", "Player stopped responding" + trace);
            throw new AssertionError("player main thread stalled" + trace);
        }
    }

    private record Sample(int engine, int decode, boolean playing, int width, long position) {}

    void run() throws Exception {
        if (!"http://127.0.0.1:18763/config".equals(Config.vod().getUrl()))
            throw new AssertionError("Start with the isolated local fixture");
        VodSubscriptions.prepare();
        Intent intent = new Intent(test.getTargetContext(), VideoActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("key", "control_a")
                .putExtra("id", "control_a_1").putExtra("name", "控件对接测试")
                .putExtra("reactSourceId", "mp4备用").putExtra("reactEpisodeId", "第3集");
        VideoActivity activity = (VideoActivity) test.startActivitySync(intent);
        try {
            var service = PlaybackActivity.class.getDeclaredMethod("service");
            service.setAccessible(true);
            var method = PlaybackActivity.class.getDeclaredMethod("player");
            method.setAccessible(true);
            var decode = PlayerManager.class.getDeclaredField("decode");
            decode.setAccessible(true);
            var listener = PlayerManager.class.getDeclaredField("listener");
            listener.setAccessible(true);
            int[] engines = {PlayerSetting.ENGINE_EXO, PlayerSetting.ENGINE_EXO,
                    PlayerSetting.ENGINE_MPV, PlayerSetting.ENGINE_MPV};
            long from = 0;
            for (int i = 0; i < engines.length; i++) {
                if (i == 2 && !PlayerEngineFactory.canUseMpvHardware()) {
                    report.putString("mode_2", "skipped: incompatible virtual MediaCodec");
                    continue;
                }
                if (i > 0) main(() -> {
                    PlayerManager active = (PlayerManager) method.invoke(activity);
                    ((Player.Listener) listener.get(active)).onPlayerError(
                            new PlaybackException("local fixture fault", null, PlaybackException.ERROR_CODE_DECODING_FAILED));
                    return null;
                });
                long deadline = SystemClock.elapsedRealtime() + 15000;
                int expected = i % 2 == 0 ? PlayerEngine.HARD : PlayerEngine.SOFT;
                Sample sample = null;
                long first = -1;
                while (SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(200);
                    sample = main(() -> {
                        if (service.invoke(activity) == null) return null;
                        PlayerManager player = (PlayerManager) method.invoke(activity);
                        return player == null ? null : new Sample(player.getEngine(), decode.getInt(player),
                                player.isPlaying(), player.getVideoWidth(), player.getPosition());
                    });
                    if (sample == null || !sample.playing() || sample.width() <= 0
                            || sample.engine() != engines[i] || sample.decode() != expected) continue;
                    if (first < 0) first = sample.position();
                    if (sample.position() >= Math.max(first, from) + 1100) break;
                }
                if (first < 0 || sample == null || sample.engine() != engines[i] || sample.decode() != expected
                        || !sample.playing() || sample.position() < Math.max(first, from) + 1100)
                    throw new AssertionError("no decoded progress in mode " + i + ": " + sample);
                android.util.Log.i("RecoveryProbe", "Mode " + i + ": " + first + " to " + sample.position());
                report.putString("mode_" + i, first + " -> " + sample.position() + " ms, width=" + sample.width());
                if (first + 1000 < from) throw new AssertionError("recovery lost playback position");
                from = sample.position();
            }
            main(() -> {
                PlayerManager active = (PlayerManager) method.invoke(activity);
                var network = PlayerManager.class.getDeclaredMethod("isNetworkFailure", PlaybackException.class);
                network.setAccessible(true);
                PlaybackException remote = new PlaybackException("local network fixture", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED);
                PlaybackException format = new PlaybackException("local container fixture", null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED);
                if (!Boolean.TRUE.equals(network.invoke(active, remote)) || Boolean.TRUE.equals(network.invoke(active, format)))
                    throw new AssertionError("MPV load failure was confused with a container error");
                return null;
            });
            report.putBoolean("networkClassified", true);
            // Count emissions at the player boundary, before the host reacts to the final error.
            int errors = main(() -> {
                PlayerManager active = (PlayerManager) method.invoke(activity);
                var field = PlayerManager.class.getDeclaredField("callback");
                field.setAccessible(true);
                PlayerManager.Callback original = (PlayerManager.Callback) field.get(active);
                int[] count = {0};
                Object counter = java.lang.reflect.Proxy.newProxyInstance(
                        PlayerManager.Callback.class.getClassLoader(), new Class<?>[]{PlayerManager.Callback.class},
                        (proxy, call, args) -> {
                            if (call.getName().equals("onError")) {
                                count[0]++;
                                return null;
                            }
                            return call.invoke(original, args);
                        });
                Player.Listener events = (Player.Listener) listener.get(active);
                PlaybackException fault = new PlaybackException("local fixture fault", null,
                        PlaybackException.ERROR_CODE_DECODING_FAILED);
                try {
                    field.set(active, counter);
                    events.onPlayerError(fault);
                    events.onPlayerError(fault);
                    return count[0];
                } finally {
                    field.set(active, original);
                }
            });
            if (errors != 1) throw new AssertionError("expected one terminal error, got " + errors);
            report.putInt("terminalErrors", errors);
            report.putBoolean("injectedDecoderErrors", true);
        } finally {
            new Handler(Looper.getMainLooper()).post(activity::finish);
        }
    }
}
