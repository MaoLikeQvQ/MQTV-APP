package com.fongmi.android.tv.player;

import android.app.ActivityManager;
import android.net.ConnectivityManager;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.player.PlaybackPreset.ReadAhead;
import com.fongmi.android.tv.player.engine.PlayerEngine;
import com.fongmi.android.tv.setting.PlayerSetting;

/** Watches the current VOD engine only. An engine rebuild keeps the same failure deadline. */
final class PlaybackMonitor implements Player.Listener {
    private final PlaybackWindow window = new PlaybackWindow();
    private final Runnable checkStartup = this::checkStartup;
    private final Runnable checkReadAhead = this::checkReadAhead;
    private final Runnable onTimeout;
    private PlayerEngine engine;
    private ReadAhead readAhead = ReadAhead.NONE;
    private boolean allowDisk;

    PlaybackMonitor(Runnable onTimeout) {
        this.onTimeout = onTimeout;
    }

    void beginRound() {
        // Include time rebuilding a decoder in the fixed round budget.
        if (!window.active()) window.beginAttempt(SystemClock.elapsedRealtime());
    }

    void beginAttempt(PlayerEngine current, boolean allowDisk) {
        detach();
        engine = current;
        this.allowDisk = allowDisk;
        window.beginAttempt(SystemClock.elapsedRealtime());
        current.getPlayer().addListener(this);
        App.post(checkStartup, 250);
    }

    void detach() {
        App.removeCallbacks(checkStartup, checkReadAhead);
        if (engine != null) {
            engine.getPlayer().removeListener(this);
            // A normal episode handoff detaches this listener before the new source is consumed.
            if (readAhead.disk) engine.setReadAhead(false);
        }
        readAhead = ReadAhead.NONE;
        engine = null;
    }

    void stop() {
        detach();
        window.stop();
    }

    boolean expired() {
        return window.expired(SystemClock.elapsedRealtime());
    }

    boolean canPreloadNext() {
        if (!readAhead.next || !PlayerSetting.isAutoNext()) return false;
        Player player = engine.getPlayer();
        return player.isPlaying() && player.getRepeatMode() != Player.REPEAT_MODE_ONE && !player.isCurrentMediaItemLive();
    }

    private void checkStartup() {
        if (engine == null || !window.active()) return;
        Player player = engine.getPlayer();
        Tracks tracks = player.getCurrentTracks();
        boolean audioOnly = tracks.isTypeSelected(C.TRACK_TYPE_AUDIO) && !tracks.containsType(C.TRACK_TYPE_VIDEO);
        switch (window.observe(SystemClock.elapsedRealtime(), player.getCurrentPosition(),
                player.getPlayWhenReady(), player.isPlaying(), audioOnly)) {
            case WAITING -> App.post(checkStartup, 250);
            case PAUSED -> { /* Wait for the next play event. */ }
            case STABLE -> App.post(checkReadAhead, 2_000);
            case RETRY, EXPIRED -> onTimeout.run();
        }
    }

    private void pauseReadAhead() {
        App.removeCallbacks(checkReadAhead);
        updateReadAhead(ReadAhead.NONE);
    }

    private void updateReadAhead(ReadAhead next) {
        ReadAhead previous = readAhead;
        readAhead = next;
        if (previous.disk != next.disk) engine.setReadAhead(next.disk);
        if (previous.next && !canPreloadNext()) engine.clearPreload();
    }

    private void checkReadAhead() {
        if (!window.stable() || !allowDisk || engine == null || engine.getType() != PlayerEngine.Type.EXO) return;
        Player player = engine.getPlayer();
        if (!player.isPlaying() || player.isCurrentMediaItemLive()) {
            pauseReadAhead();
            return;
        }
        updateReadAhead(readAheadFor(player));
        App.post(checkReadAhead, 5_000);
    }

    private ReadAhead readAheadFor(Player player) {
        ActivityManager manager = App.get().getSystemService(ActivityManager.class);
        ConnectivityManager network = App.get().getSystemService(ConnectivityManager.class);
        if (manager == null || network == null) return ReadAhead.NONE;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        boolean unmetered;
        try {
            manager.getMemoryInfo(info);
            unmetered = network.getActiveNetwork() != null && !network.isActiveNetworkMetered();
        } catch (SecurityException denied) {
            // An embedded SDK host may not grant network-state access.
            return ReadAhead.NONE;
        }
        long duration = player.getDuration();
        long remaining = duration > 0 ? Math.max(0, duration - player.getCurrentPosition()) : C.TIME_UNSET;
        return PlaybackPreset.readAhead(readAhead, unmetered, info.lowMemory,
                player.getTotalBufferedDuration(), remaining, player.getPlaybackParameters().speed);
    }

    @Override
    public void onRenderedFirstFrame() {
        window.firstFrame();
    }

    private void watchRebuffer() {
        if (engine == null || !window.stable()) return;
        Player player = engine.getPlayer();
        if (player.getPlaybackState() != Player.STATE_BUFFERING) return;
        if (!window.beginRebuffer(SystemClock.elapsedRealtime(), player.getPlayWhenReady())) return;
        pauseReadAhead();
        App.post(checkStartup, 250);
    }

    @Override
    public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        // The delayed overload replaces any pending check for this runnable.
        if (window.active()) App.post(checkStartup, 0);
        else if (playWhenReady) watchRebuffer();
    }

    @Override
    public void onIsPlayingChanged(boolean playing) {
        if (engine == null || engine.getPlayer().getPlaybackState() == Player.STATE_ENDED) return;
        if (!playing) pauseReadAhead();
        else if (window.stable()) App.post(checkReadAhead, 2_000);
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_ENDED) stop();
        else if (state == Player.STATE_BUFFERING) watchRebuffer();
    }

    @Override
    public void onPositionDiscontinuity(@NonNull Player.PositionInfo previous, @NonNull Player.PositionInfo current, int reason) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return;
        watchRebuffer();
        window.seek(SystemClock.elapsedRealtime());
        pauseReadAhead();
        if (window.stable() && engine != null && engine.getPlayer().isPlaying()) App.post(checkReadAhead, 2_000);
    }
}
