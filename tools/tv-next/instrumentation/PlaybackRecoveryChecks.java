package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.EpgData;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.player.engine.PlayerEngine;
import com.fongmi.android.tv.player.engine.PlayerEngineFactory;
import com.fongmi.android.tv.server.process.Action;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.ui.activity.LiveActivity;
import com.fongmi.android.tv.ui.activity.PlaybackActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.EpgDataAdapter;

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

    private void switchWhilePaused(PlayerManager active, java.lang.reflect.Field listener, int code) throws Exception {
        long id = main(() -> {
            active.pause();
            active.setRepeatOne(true);
            active.setSpeed(1.25f);
            long request = active.getPlaybackId();
            Player.Listener previous = (Player.Listener) listener.get(active);
            PlaybackException fault = new PlaybackException("local fixture fault", null, code);
            previous.onPlayerError(fault);
            Object next = listener.get(active);
            if (request == 0 || next == null || next == previous) throw new AssertionError("missing decoder handoff");
            previous.onPlayerError(fault);
            if (listener.get(active) != next) throw new AssertionError("late error consumed another fallback");
            return request;
        });
        SystemClock.sleep(500);
        main(() -> {
            if (active.getPlaybackId() != id) throw new AssertionError("request changed across decoder switch");
            if (active.getPlayer().getPlayWhenReady() || active.isPlaying()) throw new AssertionError("lost pause");
            if (!active.isRepeatOne() || Math.abs(active.getSpeed() - 1.25f) > 0.01f)
                throw new AssertionError("lost repeat or speed on engine " + active.getEngine());
            active.setRepeatOne(false);
            active.setSpeed(1f);
            active.play();
            return null;
        });
    }

    private PlayerManager waitForEpisode(Callable<PlayerManager> current, String episode) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 20_000;
        while (SystemClock.elapsedRealtime() < deadline) {
            PlayerManager playing = main(() -> {
                PlayerManager active = current.call();
                if (active == null || active.getUrl() == null || !active.isPlaying()
                        || active.getVideoWidth() <= 0 || active.getPosition() < 500) return null;
                return episode.equals(Uri.parse(active.getUrl()).getQueryParameter("episode")) ? active : null;
            });
            if (playing != null) return playing;
            SystemClock.sleep(150);
        }
        throw new AssertionError("episode " + episode + " did not play");
    }

    void runGuide(Channel channel) throws Exception {
        LiveConfig config = LiveConfig.get();
        int group = config.getHome().getGroups().indexOf(channel.getGroup());
        int index = channel.getGroup().getChannel().indexOf(channel);
        Intent intent = new Intent(test.getTargetContext(), LiveActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("reactPlayback", true).putExtra("empty", false).putExtra("reactLiveGroupIndex", group)
                .putExtra("reactLiveChannelIndex", index).putExtra("reactLiveConfigId", config.getConfig().getId());
        LiveActivity activity = (LiveActivity) test.startActivitySync(intent);
        try {
            var service = PlaybackActivity.class.getDeclaredMethod("service");
            var method = PlaybackActivity.class.getDeclaredMethod("player");
            var adapter = LiveActivity.class.getDeclaredField("mEpgDataAdapter");
            service.setAccessible(true);
            method.setAccessible(true);
            adapter.setAccessible(true);
            Callable<PlayerManager> current = () -> service.invoke(activity) == null ? null : (PlayerManager) method.invoke(activity);
            waitForEpisode(current, "9");
            long deadline = SystemClock.elapsedRealtime() + 6000;
            while (SystemClock.elapsedRealtime() < deadline
                    && main(() -> ((EpgDataAdapter) adapter.get(activity)).getItemCount()) != 4) SystemClock.sleep(100);
            var shows = main(() -> channel.getGuide(activity.getZoneId()).getList());
            if (shows.size() != 4 || main(() -> ((EpgDataAdapter) adapter.get(activity)).getItemCount()) != 4)
                throw new AssertionError("expected four days on the live player");
            EpgData now = shows.get(2);
            if (!now.isInRange()) throw new AssertionError("wrong live program");
            showGuide(activity, channel);
            checkGuideSwitch(activity, current, shows.get(1), true);
            checkGuideSwitch(activity, current, now, false);
            report.putBoolean("verifiedLiveReplay", true);
        } finally {
            main(() -> { activity.finish(); return null; });
        }
    }

    private void showGuide(LiveActivity activity, Channel channel) throws Exception {
        main(() -> {
            if ("leanback".equals(BuildConfig.FLAVOR)) {
                for (String method : new String[]{"hideUI", "hideControl"}) {
                    var hide = LiveActivity.class.getDeclaredMethod(method);
                    hide.setAccessible(true);
                    hide.invoke(activity);
                }
                View list = activity.findViewById(R.id.recycler);
                long now = SystemClock.uptimeMillis();
                activity.dispatchKeyEvent(center(now, KeyEvent.ACTION_DOWN, 1, 0));
                activity.dispatchKeyEvent(center(now, KeyEvent.ACTION_UP, 2, 0));
                if (list.isShown()) throw new AssertionError("foreign key release opened channel list");
                activity.dispatchKeyEvent(center(now, KeyEvent.ACTION_UP, 1, KeyEvent.FLAG_CANCELED));
                activity.dispatchKeyEvent(center(now, KeyEvent.ACTION_UP, 1, 0));
                if (list.isShown()) throw new AssertionError("cancelled or duplicate release opened channel list");
                activity.dispatchKeyEvent(center(now, KeyEvent.ACTION_DOWN, 1, 0));
                activity.dispatchKeyEvent(center(now, KeyEvent.ACTION_UP, 1, 0));
                if (!list.isShown()) throw new AssertionError("paired key did not open channel list");
                report.putBoolean("verifiedRemotePairing", true);
            } else {
                var show = LiveActivity.class.getDeclaredMethod("showUI");
                show.setAccessible(true);
                show.invoke(activity);
            }
            var guide = LiveActivity.class.getDeclaredMethod("showEpg", Channel.class);
            guide.setAccessible(true);
            guide.invoke(activity, channel);
            return null;
        });
        long deadline = SystemClock.elapsedRealtime() + 3500;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(() -> {
                RecyclerView list = activity.findViewById(R.id.epgData);
                var row = list.findViewHolderForAdapterPosition(2);
                return row != null && row.itemView.isShown() && row.itemView.isSelected();
            })) {
                report.putBoolean("verifiedVisibleGuide", true);
                return;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("live program not selected on screen");
    }

    private static KeyEvent center(long down, int action, int device, int flags) {
        return new KeyEvent(down, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_DPAD_CENTER,
                0, 0, device, 0, flags);
    }

    private void checkGuideSwitch(LiveActivity activity, Callable<PlayerManager> current, EpgData program,
                                  boolean replay) throws Exception {
        long before = main(() -> {
            long id = current.call().getPlaybackId();
            activity.onItemClick(program);
            return id;
        });
        waitForEpisode(() -> {
            PlayerManager player = current.call();
            if (player == null || before == player.getPlaybackId() || player.getUrl() == null) return null;
            String start = Uri.parse(player.getUrl()).getQueryParameter("replay");
            if (!replay) return start == null ? player : null;
            return Long.toString(program.getStartTime() / 1000).equals(start) ? player : null;
        }, "9");
    }

    private void checkAutoNext(Callable<PlayerManager> current) throws Exception {
        PlayerManager first = waitForEpisode(current, "7");
        var ended = new java.util.concurrent.atomic.AtomicBoolean();
        Player.Listener listener = new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) ended.set(true);
            }
        };
        Player original = main(() -> {
            if (first.getEngine() != PlayerSetting.ENGINE_EXO || first.getDuration() < 10_000)
                throw new AssertionError("requires a local Exo clip of at least 10 seconds");
            Player player = first.getPlayer();
            player.addListener(listener);
            first.seekTo(first.getDuration() - 8_000);
            return player;
        });
        try {
            waitForEpisode(current, "8");
            if (!ended.get()) throw new AssertionError("missing natural end of episode 7");
            report.putBoolean("naturalAutoNext", true);
        } finally {
            main(() -> { original.removeListener(listener); return null; });
        }
    }

    void run(boolean autoNext) throws Exception {
        if (!"http://127.0.0.1:18763/config".equals(Config.vod().getUrl()))
            throw new AssertionError("Start with the isolated local fixture");
        VodSubscriptions.prepare();
        Intent intent = new Intent(test.getTargetContext(), VideoActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("key", "control_a")
                .putExtra("id", "control_a_1").putExtra("name", "控件对接测试")
                .putExtra("reactSourceId", "mp4备用").putExtra("reactEpisodeId", autoNext ? "第7集" : "第3集");
        VideoActivity activity = (VideoActivity) test.startActivitySync(intent);
        try {
            var service = PlaybackActivity.class.getDeclaredMethod("service");
            service.setAccessible(true);
            var method = PlaybackActivity.class.getDeclaredMethod("player");
            method.setAccessible(true);
            if (autoNext) {
                checkAutoNext(() -> service.invoke(activity) == null ? null : (PlayerManager) method.invoke(activity));
                return;
            }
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
                if (i > 0) {
                    int code = i == 1 ? PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
                            : PlaybackException.ERROR_CODE_DECODING_FAILED;
                    switchWhilePaused(main(() -> (PlayerManager) method.invoke(activity)), listener, code);
                }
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
            report.putBoolean("preservedPausedState", true);
            report.putBoolean("ignoredStaleError", true);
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
            // Queue two LAN commands on the main thread. Only the first may reach its original item.
            var control = Action.class.getDeclaredMethod("postControl", java.util.function.Consumer.class);
            control.setAccessible(true);
            Action action = new Action();
            var received = new java.util.concurrent.atomic.AtomicInteger();
            java.util.function.Consumer<Object> count = ignored -> received.incrementAndGet();
            main(() -> { control.invoke(action, count); return null; });
            main(() -> {
                if (received.get() != 1) throw new AssertionError("active item lost control");
                control.invoke(action, count);
                ((PlayerManager) method.invoke(activity)).stop();
                return null;
            });
            main(() -> {
                if (received.get() != 1) throw new AssertionError("control outlived its item");
                return null;
            });
            report.putBoolean("scopedControls", true);
        } finally {
            new Handler(Looper.getMainLooper()).post(activity::finish);
        }
    }
}
