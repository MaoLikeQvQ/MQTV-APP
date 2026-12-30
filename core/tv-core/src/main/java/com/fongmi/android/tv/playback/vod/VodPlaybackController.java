package com.fongmi.android.tv.playback.vod;

import androidx.media3.common.C;
import androidx.media3.common.MediaMetadata;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.playback.PlaybackResult;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.Setting;

import java.util.Collections;
import java.util.List;

public class VodPlaybackController {

    private static final String PUSH_PREFIX = "push://";
    private static final String SEARCH_PREFIX = "msearch:";

    private final VodPlaybackHost host;
    private final VodDataSource dataSource;
    private final VodPlaybackState state;
    private final VodHistoryPolicy historyPolicy;
    private final VodFallbackPolicy fallbackPolicy;
    private final VodPreloader preloader;
    private History lastHistory;
    private Flag requestedFlag;
    private String requestedEpisode = "";
    private long requestedPosition;
    private record DetailRetry(VodPlayRequest request, String error) {}
    private DetailRetry detailRetry;

    public VodPlaybackController(VodPlaybackHost host, VodDataSource dataSource, VodPlaybackState state) {
        this.host = host;
        this.dataSource = dataSource;
        this.state = state;
        this.historyPolicy = new VodHistoryPolicy();
        this.fallbackPolicy = new VodFallbackPolicy(this, state, host, dataSource);
        this.preloader = new VodPreloader(host, dataSource, state);
    }

    public void reset() {
        requestedFlag = null;
        requestedEpisode = "";
        detailRetry = null;
        preloader.clear();
        state.reset();
    }

    public void checkId(String sourceId, String episodeId) {
        if (sourceId != null || episodeId != null) state.requestSelection(sourceId, episodeId);
        checkId();
    }

    public void checkId() {
        String id = resolveVodId();
        if (id.isEmpty() || id.startsWith(SEARCH_PREFIX)) detailEmpty(false);
        else if (!state.isDetailRequested(host.getVodKey(), id)) requestDetail();
    }

    private String resolveVodId() {
        String id = host.getVodId();
        if (!id.startsWith(PUSH_PREFIX)) return id;
        host.usePushId(id.substring(PUSH_PREFIX.length()));
        return host.getVodId();
    }

    public void requestDetail() {
        String key = host.getVodKey();
        String id = host.getVodId();
        state.setDetailRequest(key, id);
        dataSource.detailContent(key, id);
    }

    public void onDetailResult(VodDetailResult detail) {
        if (detail == null || !detail.matches(host.getVodKey(), host.getVodId())) return;
        Result result = detail.result();
        if (detailRetry != null) {
            DetailRetry retry = detailRetry;
            detailRetry = null;
            if (retry.request() == state.getPlayingRequest()) retryWithFreshDetail(retry, result);
            return;
        }
        if (result.getList().isEmpty()) detailEmpty(result.hasMsg());
        else detailLoaded(result.getVod());
        host.showDetailMessage(result.getMsg());
    }

    public void updateVod(Vod item) {
        if (preloader.isRequestPending()) return;
        History history = state.getHistory();
        replaceVodId(history, item.getId());
        mergeFlags(item.getFlags());
        updateHistory(history, item);
        host.renderVodUpdate(item);
        publishActivePlaybackMetadata();
    }

    /** Merge directory discoveries only; never cancel a preload, seek or request playback. */
    public void mergeDetailUpdate(Vod item) {
        if (state.getHistory() == null) return;
        mergeFlags(item.getFlags());
        publishActivePlaybackMetadata();
    }

    private void updateHistory(History history, Vod item) {
        String pic = item.getPic();
        String name = item.getName();
        boolean hasPic = !pic.isEmpty();
        boolean hasName = !name.isEmpty();
        if (hasPic) history.setVodPic(pic);
        if (hasName) history.setVodName(name);
        if (hasName || hasPic) historyPolicy.saveCurrent(history);
    }

    private void publishActivePlaybackMetadata() {
        Episode episode = findEpisode(state.getActiveRequest());
        if (episode != null) publishPlaybackMetadata(episode);
    }

    private void replaceVodId(History history, String id) {
        if (id.isEmpty() || id.equals(host.getVodId())) return;
        String oldKey = host.getHistoryKey();
        host.setVodId(id);
        String newKey = host.getHistoryKey();
        if (Setting.isIncognito()) {
            history.setKey(newKey);
            return;
        }
        history.replace(newKey);
        Keep.replace(oldKey, newKey);
    }

    public void onPlaybackResult(PlaybackResult<VodPlayRequest> playback) {
        if (playback == null || cannotApply(playback)) return;
        applyPlaybackResult(playback.result(), playback.request());
    }

    private void applyPlaybackResult(Result result, VodPlayRequest request) {
        Episode episode = findEpisode(request);
        if (episode == null) return;
        applyPlaybackState(result, request);
        renderPlaybackResult(result);
        historyPolicy.applyPlaybackPosition(state.getHistory(), result.getPosition(), request.isReplay());
        host.loadDanmaku(result, state.getHistory(), episode);
        startPlayback(result, startPositionMs(), episode);
        preloader.update(result);
    }

    private void applyPlaybackState(Result result, VodPlayRequest request) {
        state.setQuality(result);
        state.setPlayingRequest(request);
        state.setUseParse(result.isUseParse());
        result.getUrl().set(state.getQualityPosition());
    }

    private void renderPlaybackResult(Result result) {
        host.renderUseParse(state.isUseParse());
        host.renderQuality(result, result.getUrl().isMulti());
        if (result.hasDesc()) host.renderDescription(result.getDesc());
        if (result.hasArtwork()) host.renderArtwork(result.getArtwork());
    }

    private void startPlayback(Result result, long startPositionMs, Episode episode) {
        MediaMetadata metadata = publishPlaybackMetadata(episode);
        host.startPlayback(result, state.isUseParse(), startPositionMs, metadata);
    }

    public void onSearchResult(Result result) {
        fallbackPolicy.onSearchResult(result);
    }

    private String fallbackEpisode() {
        if (!requestedEpisode.isEmpty()) return requestedEpisode;
        return state.getHistory() == null ? "" : state.getHistory().getVodRemarks();
    }

    boolean matchesFallbackEpisode(Flag line) {
        String name = fallbackEpisode();
        if (name.isEmpty()) return !line.getEpisodes().isEmpty();
        Episode target = ResumeEpisode.find(line.getEpisodes(), Episode::getName, name);
        return target != null && !target.getUrl().isBlank();
    }

    void fallbackFlag(Flag item) {
        Episode target = ResumeEpisode.find(item.getEpisodes(), Episode::getName, fallbackEpisode());
        if (target != null) {
            // Preserve the resume point when the label changes from e.g. 第5集 to 05.
            History history = state.getHistory();
            history.setVodRemarks(target.getName());
            if (!requestedEpisode.isEmpty()) {
                history.setPosition(requestedPosition);
                history.setDuration(C.TIME_UNSET);
            }
            requestedEpisode = "";
        }
        selectFlag(item, true, target);
    }

    private void markExplicitSelection() {
        requestedFlag = null;
        requestedEpisode = "";
        state.clearInitialSelection();
        state.markExplicitSelection();
    }

    public void selectFlag(Flag item) {
        markExplicitSelection();
        selectFlag(item, false);
    }

    private void selectFlag(Flag item, boolean force) {
        selectFlag(item, force, null);
    }

    private void selectFlag(Flag item, boolean force, Episode target) {
        if (!state.hasFlags()) return;
        Flag selected = resolveFlag(item);
        if (!force && selected.isSelected()) return;
        preloader.clear();
        for (Flag flag : state.getFlags()) flag.setSelected(selected);
        host.renderFlagSelection(selected);
        host.renderEpisodes(selected.getEpisodes());
        host.renderQualityVisible(false);
        if (target == null) seamless(selected);
        else playSelectedEpisode(target);
    }

    public void selectEpisode(Episode item) {
        markExplicitSelection();
        playSelectedEpisode(item);
    }

    private void playSelectedEpisode(Episode item) {
        if (!state.hasFlags()) return;
        saveCurrentHistory();
        Flag selected = state.getFlag();
        for (Flag flag : state.getFlags()) flag.toggle(flag == selected, item);
        historyPolicy.updateEpisode(state.getHistory(), state.getFlag(), item);
        host.renderEpisodeSelection(item);
        if (host.isFullscreenForPlayback()) host.showEpisodeReady(item);
        playEpisode(item);
    }

    private void playEpisode(Episode item) {
        Result result = preloader.consume(item);
        host.stopPlaybackForRefresh();
        if (result == null) requestSelectedEpisode();
        else applyPlaybackResult(result, VodPlayRequest.create(host.getVodKey(), state.getFlag(), item));
    }

    public void selectQuality(Result result) {
        if (!state.hasEpisode()) return;
        state.setQuality(result);
        state.setQualityPosition(result.getUrl().getPosition());
        preloader.clear();
        startPlayback(result, host.getPlayerPosition(), state.getEpisode());
        preloader.preloadNext();
    }

    public void selectParse(Parse item) {
        VodConfig.get().setParse(item);
        refresh();
    }

    private void mergeFlags(List<Flag> items) {
        if (items.isEmpty()) return;
        if (state.hasFlags()) {
            Flag activated = state.getFlag();
            for (Flag item : items) mergeFlag(activated, item);
            host.renderFlags(state.getFlags());
        } else {
            state.setFlags(items);
            host.renderFlags(state.getFlags());
        }
    }

    public void selectSource(Vod item) {
        markExplicitSelection();
        switchSource(item, false);
    }

    /** Select a source and its line before making the first player request. */
    public void selectSource(Vod item, Flag flag) {
        markExplicitSelection();
        String episode = state.getHistory() == null ? "" : state.getHistory().getVodRemarks();
        long position = host.getPlayerPosition();
        switchSource(item, false, flag, episode, position);
    }

    void fallbackSource(Vod item) {
        History history = state.getHistory();
        if (requestedEpisode.isEmpty()) requestedPosition = history == null ? C.TIME_UNSET : history.getPosition();
        switchSource(item, true, null, fallbackEpisode(), requestedPosition);
    }

    private void switchSource(Vod item, boolean autoFallback) {
        switchSource(item, autoFallback, null, "", C.TIME_UNSET);
    }

    private void switchSource(Vod item, boolean autoFallback, Flag flag, String episode, long position) {
        detailRetry = null;
        requestedFlag = flag;
        requestedEpisode = episode;
        requestedPosition = position;
        state.setAutoFallback(autoFallback);
        saveCurrentHistory();
        preloader.clear();
        state.clearPlayRequest();
        host.prepareSource(item);
        requestDetail();
    }

    public void search(String keyword) {
        fallbackPolicy.search(keyword, false);
    }

    public void manualSwitchSource() {
        fallbackPolicy.manualSwitchSource();
    }

    public void playbackError(String msg) {
        preloader.clear();
        VodPlayRequest request = state.getPlayingRequest();
        if (request != null) {
            if (detailRetry != null && detailRetry.request() == request) return;
            if (request.invalidatePlayback()) {
                host.stopPlaybackForRefresh();
                VodPlayRequest fresh = request.freshAttempt();
                state.setPendingRequest(fresh);
                dataSource.playerContent(fresh);
                host.onPlaybackRequested();
                return;
            }
            String refreshId = "detail:" + host.getVodKey() + "\u0000" + host.getVodId();
            if (!state.hasFailedId(refreshId) && dataSource.invalidateCachedDetail(host.getVodKey(), host.getVodId())) {
                state.addFailedId(refreshId);
                detailRetry = new DetailRetry(request, msg);
                host.stopPlaybackForRefresh();
                host.onPlaybackRequested();
                requestDetail();
                return;
            }
        }
        handlePlaybackFailure(msg);
    }

    private void retryWithFreshDetail(DetailRetry retry, Result result) {
        // Signed URLs can change. Only retry the same line and an unambiguous episode.
        VodPlayRequest request = retry.request();
        Episode previous = findEpisode(request);
        List<Flag> flags = host.getVodId().equals(result.getVod().getId()) ? result.getVod().getFlags() : List.of();
        List<Flag> lines = flags.stream().filter(item -> item.getFlag().equals(request.getFlag())).toList();
        if (previous != null && lines.size() == 1) {
            Flag line = lines.get(0);
            Episode target = line.getEpisodes().stream().filter(previous::equals).findFirst().orElse(null);
            if (target == null && !previous.getName().isEmpty()
                    && state.getFlag().getEpisodes().stream().filter(previous::matchesName).count() == 1) {
                target = ResumeEpisode.find(line.getEpisodes(), Episode::getName, previous.getName());
            }
            if (target != null && !target.getUrl().isBlank()) {
                state.clearPlayRequest();
                state.setFlags(flags);
                state.getHistory().setVodRemarks(target.getName());
                host.renderFlags(flags);
                selectFlag(line, true, target);
                if (state.getHistory().isRevSort()) reverseEpisode(true);
                return;
            }
        }
        handlePlaybackFailure(retry.error());
    }

    private void handlePlaybackFailure(String msg) {
        host.resetPlaybackForError(msg);
        VodPlayRequest request = state.getActiveRequest();
        if (!state.hasExplicitSelection() && request != null && request.allowsReadAhead(VodConfig.get().getSite(request.getKey()))) {
            fallbackPolicy.playbackError();
        }
    }

    public void setAutoNext(boolean enabled) {
        PlayerSetting.putAutoNext(enabled);
        if (!enabled) preloader.clear();
    }

    public void playbackEnded() {
        if (PlayerSetting.isAutoNext() && !host.isRepeatOne()) nextEpisode(true);
        else preloader.clear();
    }

    public void replay() {
        historyPolicy.applyPlaybackPosition(state.getHistory(), null, true);
        if (host.isPlayerEmpty()) refresh(true);
        else host.replay(Math.max(0, startPositionMs()));
    }

    public void refresh() {
        refresh(false);
    }

    private void refresh(boolean replay) {
        if (state.hasInitialSelection() || requestedFlag != null) {
            // Retry the requested detail. Its default episode may be a different file.
            requestDetail();
            return;
        }
        if (!replay) saveCurrentHistory();
        preloader.clear();
        host.stopPlaybackForRefresh();
        restorePlaybackSelection(state.getPlayingRequest());
        requestSelectedEpisode(replay, true);
    }

    public void onPlaybackServiceReady() {
        MediaMetadata metadata = state.getPlaybackMetadata();
        if (metadata != null) host.renderPlaybackMetadata(metadata);
        VodPlayRequest request = state.getPlayingRequest();
        if (request == null || host.hasPlaybackSession()) return;
        restorePlaybackSelection(request);
        requestSelectedEpisode();
    }

    private void requestSelectedEpisode() {
        requestSelectedEpisode(false, false);
    }

    private void requestSelectedEpisode(boolean replay, boolean refresh) {
        if (state.hasEpisode()) requestPlayer(state.getFlag(), state.getEpisode(), replay, refresh);
    }

    public void nextEpisode(boolean notify) {
        boolean reversed = state.getHistory() != null && state.getHistory().isRevPlay();
        moveEpisode(reversed ? -1 : 1, notify, reversed);
    }

    public void prevEpisode(boolean notify) {
        boolean reversed = state.getHistory() != null && state.getHistory().isRevPlay();
        moveEpisode(reversed ? 1 : -1, notify, reversed);
    }

    private void moveEpisode(int offset, boolean notify, boolean reversed) {
        if (!state.hasEpisode()) return;
        Episode item = state.getRelativeEpisode(offset);
        if (!item.isSelected()) selectEpisode(item);
        else if (notify && offset > 0) host.showNoNext(reversed);
        else if (notify) host.showNoPrev(reversed);
    }

    public void reverseEpisode(boolean scroll) {
        if (!state.hasFlags()) return;
        preloader.clear();
        for (Flag flag : state.getFlags()) reverseEpisodes(flag);
        host.renderReverseEpisodes(state.getFlag().getEpisodes(), scroll);
    }

    private void reverseEpisodes(Flag flag) {
        List<Episode> episodes = flag.getEpisodes();
        int position = flag.getPosition();
        Collections.reverse(episodes);
        if (position >= 0 && position < episodes.size()) flag.setPosition(episodes.size() - position - 1);
    }

    private void saveCurrentHistory() {
        if (state.getPlayingRequest() == null || !host.canTrackPlaybackProgress()) historyPolicy.save(currentHistory());
        else saveHistory(false, System.currentTimeMillis(), host.getPlayerPosition(), host.getPlayerDuration());
    }

    public void saveHistory(boolean exit, long time, long position, long duration) {
        History history = exit ? historyForExit() : currentHistory();
        if (host.isLivePlayback()) historyPolicy.saveVisit(history, exit, time);
        else historyPolicy.saveProgress(history, exit, time, position, duration);
    }

    public void onTimeChanged(long time, long position, long duration) {
        History history = currentHistory();
        if (position > 0 && duration > 0 && state.getPlayingRequest() != null)
            state.getPlayingRequest().confirmPlayback();
        historyPolicy.updateProgress(history, time, position, duration);
        // The current player grants read-ahead only after its first frame and stable progress.
        if (host.canPreloadNext() || state.getPreloadRequest() != null) preloader.preloadNext();
        if (PlayerSetting.isAutoNext() && historyPolicy.shouldAdvanceAtEnding(history, position, duration, host.isRepeatOne())) {
            nextEpisode(false);
        }
    }

    public long startPositionMs() {
        return historyPolicy.startPositionMs(state.getHistory());
    }

    private History currentHistory() {
        History history = state.getHistory();
        if (history != null) lastHistory = history;
        return history;
    }

    private History historyForExit() {
        History history = currentHistory();
        return history == null ? lastHistory : history;
    }

    public void onPreloadResult(PlaybackResult<VodPlayRequest> preload) {
        preloader.onResult(preload);
    }

    public void setOpening(long opening) {
        if (state.getHistory() != null) state.getHistory().setOpening(opening);
    }

    public void setEnding(long ending) {
        if (state.getHistory() != null) state.getHistory().setEnding(ending);
    }

    public void setScale(int scale) {
        if (state.getHistory() != null) state.getHistory().setScale(scale);
    }

    public void setRevSort(boolean revSort) {
        if (state.getHistory() != null) state.getHistory().setRevSort(revSort);
    }

    public void setRevPlay(boolean revPlay) {
        preloader.clear();
        if (state.getHistory() != null) state.getHistory().setRevPlay(revPlay);
    }

    private void detailEmpty(boolean shouldFinish) {
        if (state.hasExplicitSelection()) {
            host.renderEmptyDetail();
            return;
        }
        if (requestedEpisode.isEmpty() && !host.getVodId().isEmpty()) {
            History saved = History.find(host.getHistoryKey());
            if (saved != null && saved.canSave()) {
                requestedEpisode = saved.getVodRemarks();
                requestedPosition = saved.getPosition();
            }
        }
        if (requestedEpisode.isEmpty() && (shouldFinish || host.isFromCollect())) {
            host.finishVod();
            return;
        }
        String name = host.getVodName();
        if (name.isEmpty()) {
            host.renderEmptyDetail();
        } else {
            host.renderFallbackName(name);
            host.onDetailFallbackScheduled();
            fallbackPolicy.emptyDetail();
        }
    }

    private void detailLoaded(Vod item) {
        VodPlayRequest activeRequest = state.getActiveRequest();
        History history = applyDetail(item);
        if (state.hasFlags()) restoreDetail(activeRequest, history);
        else if (state.hasExplicitSelection()) host.resetPlaybackForError("所选线路已失效，请重新选择");
        else fallbackPolicy.emptyFlag();
    }

    private History applyDetail(Vod item) {
        item.checkPic(host.getVodPic());
        item.checkName(host.getVodName());
        List<Flag> flags = item.getFlags();
        state.setFlags(flags);
        History history = historyPolicy.findOrCreate(host.getHistoryKey(), host.getVodMark(), item);
        state.setHistory(history);
        lastHistory = history;
        host.renderDetail(item, history);
        host.renderFlags(flags);
        host.renderHistory(history);
        host.onDetailFallbackCancelled();
        return history;
    }

    private void restoreDetail(VodPlayRequest activeRequest, History history) {
        if (activeRequest == null && state.hasInitialSelection()) {
            selectInitial(history);
        } else if (requestedFlag != null) {
            Flag target = findFlag(requestedFlag);
            if (target == null || target.getEpisodes().isEmpty()) {
                host.resetPlaybackForError("所选线路已失效，请重新选择");
                return;
            }
            requestedFlag = null;
            history.setVodRemarks(requestedEpisode);
            history.setPosition(requestedPosition);
            requestedEpisode = "";
            selectFlag(target, true);
        } else if (state.isAutoFallback() && !requestedEpisode.isEmpty()) {
            for (Flag line : state.getFlags()) {
                if (!matchesFallbackEpisode(line)) continue;
                fallbackFlag(line);
                if (history.isRevSort()) reverseEpisode(true);
                return;
            }
            fallbackPolicy.emptyFlag();
            return;
        } else if (restorePlaybackSelection(activeRequest)) publishPlaybackMetadata(state.getEpisode());
        else selectFlag(history.getFlag(), true);
        if (history.isRevSort()) reverseEpisode(true);
        if (state.getPlayingRequest() != null && !host.hasPlaybackSession()) requestSelectedEpisode();
    }

    // Resolve the full selection before any playback request, including requests that transfer files.
    private void selectInitial(History history) {
        String sourceId = state.initialSource();
        String episodeId = state.initialEpisode();
        List<Flag> flags = state.getFlags();
        Flag selected = sourceId.isEmpty() ? resolveFlag(history.getFlag()) : null;
        for (int i = 0; selected == null && i < flags.size(); i++) {
            Flag flag = flags.get(i);
            if (sourceId.equals(flag.getFlag()) || sourceId.equals("line:" + i)) selected = flag;
        }
        if (selected == null || selected.getEpisodes().isEmpty()) {
            host.resetPlaybackForError("所选线路已失效，请重新选择");
            return;
        }
        if (episodeId.isEmpty()) {
            state.clearInitialSelection();
            selectFlag(selected, true);
            return;
        }
        List<Episode> episodes = selected.getEpisodes();
        Episode target = null;
        if (episodeId.startsWith("media_")) {
            for (Episode episode : episodes) {
                if (episodeId.equals(episode.stableId(host.getVodKey(), host.getVodId(), selected.getFlag()))) {
                    target = episode;
                    break;
                }
            }
        } else {
            // Existing Android playback intents also accept the original URL, label or legacy index.
            target = episodes.stream().filter(item -> episodeId.equals(item.getUrl())).findFirst().orElse(null);
            for (int i = 0; target == null && i < episodes.size(); i++) {
                Episode episode = episodes.get(i);
                if (episodeId.equals(episode.getName()) || episodeId.equals("episode:" + i)) target = episode;
            }
        }
        if (target == null) {
            host.resetPlaybackForError("所选剧集已失效，请重新选择");
            return;
        }
        state.clearInitialSelection();
        selectFlag(selected, true, target);
    }

    private boolean restorePlaybackSelection(VodPlayRequest request) {
        Flag flag = state.findFlag(host.getVodKey(), request);
        Episode episode = state.findEpisode(host.getVodKey(), flag, request);
        if (flag == null || episode == null) return false;
        for (Flag item : state.getFlags()) item.setSelected(flag);
        for (Flag item : state.getFlags()) item.toggle(item == flag, episode);
        historyPolicy.updateEpisode(state.getHistory(), flag, episode);
        host.renderFlagSelection(flag);
        host.renderEpisodes(flag.getEpisodes());
        host.renderEpisodeSelection(episode);
        host.renderQualityVisible(state.getQuality().getUrl().isMulti());
        return true;
    }

    private void requestPlayer(Flag flag, Episode episode, boolean replay, boolean refresh) {
        historyPolicy.updateEpisode(state.getHistory(), flag, episode);
        VodPlayRequest request = VodPlayRequest.create(host.getVodKey(), flag, episode, replay);
        if (refresh) request = request.freshAttempt();
        state.setPendingRequest(request);
        publishPlaybackMetadata(episode);
        dataSource.playerContent(request);
        host.onPlaybackRequested();
    }

    private Episode findEpisode(VodPlayRequest request) {
        return state.findEpisode(host.getVodKey(), request);
    }

    private MediaMetadata publishPlaybackMetadata(Episode episode) {
        MediaMetadata metadata = VodPlaybackMedia.metadata(state.getHistory(), episode);
        state.setPlaybackMetadata(metadata);
        host.renderPlaybackMetadata(metadata);
        return metadata;
    }

    private void seamless(Flag flag) {
        History history = state.getHistory();
        Episode episode = history == null ? null : flag.find(history.getVodRemarks(), host.getVodMark().isEmpty());
        host.renderQualityVisible(episode != null && episode.isSelected() && state.getQuality().getUrl().isMulti());
        if (episode == null || episode.isSelected()) return;
        history.setVodRemarks(episode.getName());
        playSelectedEpisode(episode);
    }

    private void mergeFlag(Flag activated, Flag item) {
        Flag target = findFlag(item);
        if (target == null) {
            state.getFlags().add(item);
        } else {
            target.mergeEpisodes(item.getEpisodes(), state.getHistory() != null && state.getHistory().isRevSort());
            if (target.equals(activated)) host.renderEpisodes(target.getEpisodes());
        }
    }

    private Flag resolveFlag(Flag item) {
        Flag flag = findFlag(item);
        if (flag != null) return flag;
        return state.getFlags().get(0);
    }

    private Flag findFlag(Flag item) {
        if (item != null) for (Flag flag : state.getFlags()) if (flag.equals(item)) return flag;
        return null;
    }

    private boolean cannotApply(PlaybackResult<VodPlayRequest> playback) {
        VodPlayRequest pending = state.getPendingRequest();
        VodPlayRequest request = playback.request();
        if (host.isHostFinishing() || pending == null || request == null) return true;
        // A → B → A can have identical keys but only the last request owns this session.
        return pending != request || findEpisode(request) == null || !request.accepts(playback.result());
    }
}
