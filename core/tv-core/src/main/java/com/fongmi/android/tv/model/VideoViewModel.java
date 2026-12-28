package com.fongmi.android.tv.model;

import com.fongmi.tv.core.TvCore;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.exception.ExtractException;
import com.fongmi.android.tv.playback.PlaybackResult;
import com.fongmi.android.tv.playback.vod.VodDataSource;
import com.fongmi.android.tv.playback.vod.VodDetailResult;
import com.fongmi.android.tv.playback.vod.VodPlayRequest;
import com.fongmi.android.tv.playback.vod.VodPlaybackController;
import com.fongmi.android.tv.playback.vod.VodPlaybackHost;
import com.fongmi.android.tv.playback.vod.VodPlaybackState;

public class VideoViewModel extends SiteViewModel implements VodDataSource {

    private final MutableLiveData<VodDetailResult> detail;
    private final MutableLiveData<PlaybackResult<VodPlayRequest>> preload;
    private final MutableLiveData<PlaybackResult<VodPlayRequest>> playback;
    private final ViewModelTaskRunner<TaskType> requestTasks;
    private final VodPlaybackState playbackState;
    private final java.util.Map<String, Long> routeLatencies = new java.util.concurrent.ConcurrentHashMap<>();

    public long routeLatency(String key, String id) {
        return routeLatencies.getOrDefault(detailCacheKey(key, id), -1L);
    }

    private String detailCacheKey(String key, String id) {
        return "mobile-route-detail-v1:" + key + ":" + id + ":"
                + com.fongmi.android.tv.api.config.SearchSources.identity(com.fongmi.android.tv.api.config.VodConfig.get().getSite(key));
    }

    public void invalidateRouteDetail(String key, String id) {
        PageCache.remove(detailCacheKey(key, id));
    }

    /** Keep route discovery results private and copy them: playback mutates flags and episodes. */
    public Result routeDetail(String key, String id) throws Exception {
        if (!"mobile".equals(TvCore.options().flavor())) return SiteApi.detailContent(key, id);
        com.fongmi.android.tv.bean.Site site = com.fongmi.android.tv.api.config.VodConfig.get().getSite(key);
        String identity = detailCacheKey(key, id);
        boolean privateSession = com.fongmi.android.tv.setting.Setting.isIncognito();
        // Native Quark IDs require the matching persisted file registry. Its encrypted
        // snapshot owns refresh and ordering; legacy page snapshots cannot restore it.
        boolean nativeQuark = com.fongmi.android.tv.api.netdisk.WoggSpider.supports(site.getApi());
        PageCache.Entry cached = privateSession || nativeQuark ? null : PageCache.read(identity);
        if (cached != null && cached.fresh() && cached.requestMs() >= 0) {
            routeLatencies.put(identity, cached.requestMs());
            android.util.Log.d("VodTiming", "detail disk cache hit " + key);
            return cached.result();
        }
        long start = android.os.SystemClock.elapsedRealtime();
        Result result;
        try {
            result = SiteApi.detailContent(key, id);
        } catch (Exception e) {
            if (cached == null) throw e;
            android.util.Log.w("VodTiming", "Detail update failed; using saved episodes", e);
            return cached.result();
        }
        long requestMs = android.os.SystemClock.elapsedRealtime() - start;
        routeLatencies.put(identity, requestMs);
        if (site.getType() == 0 || site.getType() == 1) {
            // CMS often puts an HTML player before its direct HLS line. Existing history still selects by flag.
            result.getVod().getFlags().sort(java.util.Comparator.comparingInt(flag ->
                    !flag.getEpisodes().isEmpty() && com.fongmi.android.tv.utils.Sniffer.isVideoFormat(flag.getEpisodes().get(0).getUrl()) ? 0 : 1));
        }
        android.util.Log.d("VodTiming", "detail " + key + " " + (android.os.SystemClock.elapsedRealtime() - start) + " ms");
        if (!privateSession && !nativeQuark && !com.fongmi.android.tv.setting.Setting.isIncognito()
                && !result.getList().isEmpty() && !result.getVod().getFlags().isEmpty()) {
            PageCache.write(identity, result, requestMs);
        }
        return result;
    }

    public VideoViewModel() {
        detail = new MutableLiveData<>();
        preload = new MutableLiveData<>();
        playback = new MutableLiveData<>();
        requestTasks = new ViewModelTaskRunner<>(TaskType.class);
        playbackState = new VodPlaybackState();
    }

    public LiveData<VodDetailResult> getDetail() {
        return detail;
    }

    public LiveData<PlaybackResult<VodPlayRequest>> getPreload() {
        return preload;
    }

    public LiveData<PlaybackResult<VodPlayRequest>> getPlayback() {
        return playback;
    }

    public VodPlaybackController createPlaybackController(VodPlaybackHost host) {
        return new VodPlaybackController(host, this, playbackState);
    }

    @Override
    public void detailContent(String key, String id) {
        requestTasks.execute(
                TaskType.DETAIL,
                Constant.TIMEOUT_VOD,
                () -> new VodDetailResult(key, id, routeDetail(key, id)),
                detail::postValue,
                error -> detail.postValue(new VodDetailResult(key, id, handleError(error))));
    }

    @Override
    public void playerContent(VodPlayRequest request) {
        loadPlayback(request, TaskType.PLAYBACK, playback);
    }

    @Override
    public void preloadContent(VodPlayRequest request) {
        loadPlayback(request, TaskType.PRELOAD, preload);
    }

    private void loadPlayback(VodPlayRequest request, TaskType type, MutableLiveData<PlaybackResult<VodPlayRequest>> output) {
        requestTasks.execute(
                type,
                Constant.TIMEOUT_VOD,
                () -> {
                    long start = android.os.SystemClock.elapsedRealtime();
                    Result result = type == TaskType.PRELOAD
                            ? request.readAheadResult(com.fongmi.android.tv.api.config.VodConfig.get().getSite(request.getKey()))
                            : SiteApi.playerContent(request.getKey(), request.getFlag(), request.getId());
                    android.util.Log.d("VodTiming", "resolve " + request.getKey() + " / " + request.getFlag() + " " + (android.os.SystemClock.elapsedRealtime() - start) + " ms, parse=" + result.getParse());
                    return new PlaybackResult<>(request, result);
                },
                output::postValue,
                error -> output.postValue(new PlaybackResult<>(request, handleError(error))));
    }

    private Result handleError(Throwable error) {
        error.printStackTrace();
        return error instanceof ExtractException ? Result.error(error.getMessage()) : Result.empty();
    }

    @Override
    protected void onCleared() {
        requestTasks.cancelAll();
        routeLatencies.clear();
        playbackState.reset();
        super.onCleared();
    }

    private enum TaskType {DETAIL, PLAYBACK, PRELOAD}
}
