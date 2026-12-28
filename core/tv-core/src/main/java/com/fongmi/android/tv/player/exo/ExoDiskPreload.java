package com.fongmi.android.tv.player.exo;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PriorityTaskManager;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.preload.DiskPreloadManager;

import com.fongmi.android.tv.player.PlaybackPreset;
import com.github.catvod.utils.Path;

public class ExoDiskPreload {

    private final PriorityTaskManager priorityTaskManager;
    private DiskPreloadManager manager;
    private MediaItem mediaItem;
    private ExoPlayer player;

    public ExoDiskPreload() {
        this.priorityTaskManager = new PriorityTaskManager();
    }

    public void start(ExoPlayer player, MediaItem mediaItem) {
        this.mediaItem = mediaItem;
        this.player = player;
        restart();
    }

    public void stop() {
        stopManager();
        player = null;
        mediaItem = null;
    }

    public void release() {
        stop();
    }

    private void restart() {
        stopManager();
        if (player == null || mediaItem == null) return;
        if (!PlaybackPreset.canWriteAhead(Path.available(Path.exoCache()))) return;
        Cache scoped = ExoMediaSourceFactory.cacheFor(mediaItem);
        if (scoped == null) return;
        manager = new DiskPreloadManager.Builder(scoped,
                ExoMediaSourceFactory.createUpstreamDataSourceFactory(mediaItem), ExoUtil.buildRenderersFactory())
                .setPriorityTaskManager(priorityTaskManager)
                .build();
        player.setPriorityTaskManager(priorityTaskManager);
        manager.start(player, mediaItem, createOptions());
    }

    private void stopManager() {
        if (manager == null) return;
        manager.release();
        manager = null;
        if (player != null) player.setPriorityTaskManager(null);
    }

    private DiskPreloadManager.Options createOptions() {
        PlaybackPreset.Budget budget = ExoPlayerSession.preloadBudget();
        return DiskPreloadManager.Options.builder()
                .setDurationMs(budget.diskDurationMs())
                .setMaxThreads(budget.diskThreads())
                .build();
    }
}
