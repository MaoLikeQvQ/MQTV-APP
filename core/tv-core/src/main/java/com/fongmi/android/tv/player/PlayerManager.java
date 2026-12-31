package com.fongmi.android.tv.player;

import com.fongmi.tv.core.TvCore;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaChapter;
import androidx.media3.common.MediaEdition;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.danmaku.DanmakuConfig;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.tv.core.R;
import com.fongmi.android.tv.bean.Danmaku;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.impl.ParseCallback;
import com.fongmi.android.tv.player.effect.PlayerEffectManager;
import com.fongmi.android.tv.player.effect.audio.AudioEffectBands;
import com.fongmi.android.tv.player.engine.PlayerEngine;
import com.fongmi.android.tv.player.engine.PlayerEngine.SecondarySubtitleState;
import com.fongmi.android.tv.player.engine.PlayerEngineFactory;
import com.fongmi.android.tv.player.media.PlaySpec;
import com.fongmi.android.tv.player.parse.ParseJob;
import com.fongmi.android.tv.player.track.TrackUtil;
import com.fongmi.android.tv.setting.DanmakuSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.SpeedSetting;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.google.common.net.HttpHeaders;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PlayerManager implements ParseCallback {

    private final PlayerEffectManager effects;
    private final Runnable runnable;
    private final Callback callback;
    private PendingPreload pendingPreload;
    private PlayerEngine engine;
    private VideoSize videoSize;
    private ParseJob parseJob;
    private PlaySpec spec;
    private Player player;
    private Player.Listener listener = new AttemptListener();
    // Only the player thread advances the id. HTTP commands capture it before posting to that thread.
    private long sequence;
    private volatile long playbackId;

    private long pendingStartPositionMs;
    private boolean danmakuEnabled;
    private boolean initTrack;
    private int retry;
    private int decode;
    private final AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
    private final PlaybackMonitor monitor = new PlaybackMonitor(this::onPlayTimeout);
    private boolean automaticRecovery;
    private boolean recoveryFinished;
    private PlayerEngine.Type recoveryEngine;
    private String originalFormat;

    public void setAutomaticRecovery(boolean enabled) {
        if (automaticRecovery == enabled) return;
        if (automaticRecovery) monitor.stop();
        automaticRecovery = enabled;
        recoveryEngine = null;
        recovery.reset();
    }

    public PlayerManager(Callback callback) {
        this.callback = callback;
        this.decode = PlayerEngine.HARD;
        this.runnable = this::onPlayTimeout;
        this.pendingStartPositionMs = C.TIME_UNSET;
        this.engine = PlayerEngineFactory.create(decode, listener);
        this.effects = new PlayerEffectManager(() -> engine);
        this.danmakuEnabled = DanmakuSetting.isShow();
        this.player = engine.getPlayer();
    }

    public void release() {
        endRequest();
        if (engine != null) engine.release();
        engine = null;
        player = null;
    }

    public Player getPlayer() {
        return player;
    }

    private void setPlayer(Player player) {
        this.player = player;
        callback.onPlayerRebuild(player);
    }

    public Tracks getCurrentTracks() {
        return player.getCurrentTracks();
    }

    public int getAudioChannelCount() {
        return engine == null ? Format.NO_VALUE : engine.getAudioChannelCount();
    }

    public List<MediaChapter> getCurrentMediaChapters() {
        return player.getCurrentMediaChapters();
    }

    public List<MediaEdition> getCurrentMediaEditions() {
        return player.getCurrentMediaEditions();
    }

    public MediaItem getCurrentMediaItem() {
        return player.getCurrentMediaItem();
    }

    public int getPlaybackState() {
        return player.getPlaybackState();
    }

    public boolean isPlaying() {
        return player.isPlaying();
    }

    public boolean isReleased() {
        return player == null;
    }

    public String getUrl() {
        return spec != null ? spec.getUrl() : null;
    }

    public String getKey() {
        return spec != null ? spec.getKey() : null;
    }

    public List<Danmaku> getDanmakus() {
        return spec != null ? spec.getDanmakus() : List.of();
    }

    private void notifyDanmakuSourceChanged() {
        callback.onDanmakuSourceChanged(getSelectedDanmakuUri());
    }

    public MediaMetadata getMetadata() {
        return spec != null ? spec.getMetadata() : null;
    }

    public String getMediaTitle() {
        MediaMetadata metadata = getMetadata();
        if (metadata == null) return "";
        CharSequence title = !TextUtils.isEmpty(metadata.displayTitle) ? metadata.displayTitle : metadata.title;
        if (TextUtils.isEmpty(title)) title = metadata.artist;
        return TextUtils.isEmpty(title) ? "" : title.toString();
    }

    public void setMetadata(@NonNull MediaMetadata metadata) {
        if (spec == null || metadata.equals(spec.getMetadata())) return;
        spec.setMetadata(metadata);
        if (TextUtils.isEmpty(spec.getUrl())) return;
        MediaItem current = player.getCurrentMediaItem();
        if (current != null) player.replaceMediaItem(player.getCurrentMediaItemIndex(), current.buildUpon().setMediaMetadata(metadata).build());
    }

    public Map<String, String> getHeaders() {
        return spec == null || spec.getHeaders() == null ? new HashMap<>() : spec.getHeaders();
    }

    public float getSpeed() {
        return player.getPlaybackParameters().speed;
    }

    public boolean isEmpty() {
        return spec == null || TextUtils.isEmpty(spec.getUrl());
    }

    public boolean hasPlaySpec() {
        return spec != null;
    }

    /** Zero means no request owns the player. Decoder changes keep the same id. */
    public long getPlaybackId() {
        return playbackId;
    }

    public boolean canPreloadNext() {
        return automaticRecovery && monitor.canPreloadNext();
    }

    public boolean isPortrait() {
        return getVideoHeight() > getVideoWidth();
    }

    public boolean isLandscape() {
        return getVideoWidth() > getVideoHeight();
    }

    public boolean isLive() {
        return player.getCurrentMediaItem() != null && player.isCurrentMediaItemLive();
    }

    public boolean isVod() {
        return player.getCurrentMediaItem() != null && !player.isCurrentMediaItemLive();
    }

    public boolean haveTrack(int type) {
        return TrackUtil.count(getCurrentTracks(), type) > 0;
    }

    public boolean haveEdition() {
        return !getCurrentMediaEditions().isEmpty();
    }

    public boolean haveChapter() {
        return !getCurrentMediaChapters().isEmpty();
    }

    public boolean haveDanmaku() {
        return spec != null && spec.getSelectedDanmaku() != null;
    }

    public boolean canSetOpening(long position, long duration) {
        return position > 0 && duration > 0 && position <= Constant.getOpEdLimit(duration);
    }

    public boolean canSetEnding(long position, long duration) {
        return position > 0 && duration > 0 && duration - position <= Constant.getOpEdLimit(duration);
    }

    public int getVideoWidth() {
        return videoSize == null ? 0 : videoSize.width;
    }

    public int getVideoHeight() {
        return videoSize == null ? 0 : videoSize.height;
    }

    public long getPosition() {
        long position = player.getCurrentPosition();
        if (automaticRecovery && position > 0 && player.isPlaying()) recovery.recordProgress(position);
        return position;
    }

    public String getSizeText() {
        return (getVideoWidth() == 0 && getVideoHeight() == 0) ? "" : getVideoWidth() + " x " + getVideoHeight();
    }

    public String getDecodeText() {
        return ResUtil.getStringArray(R.array.select_decode)[decode];
    }

    public boolean canSetAudioSetting() {
        return effects.canSetAudioSetting();
    }

    public AudioEffectBands getAudioSettingBands() {
        return effects.getAudioSettingBands();
    }

    public int getAudioSettingError() {
        return effects.getAudioSettingError();
    }

    public boolean canSetVideoSetting() {
        return effects.canSetVideoSetting();
    }

    public int getVideoSettingError() {
        return effects.getVideoSettingError();
    }

    public boolean supportsVideoSharpness() {
        return effects.supportsVideoSharpness();
    }

    public int getEngine() {
        return isMpvEngine() ? PlayerSetting.ENGINE_MPV : PlayerSetting.ENGINE_EXO;
    }

    public void setEngine(int targetEngine) {
        PlayerSetting.putEngine(targetEngine);
        if (isEmpty() || PlayerEngineFactory.matches(engine, spec)) return;
        PlaybackSnapshot snapshot = PlaybackSnapshot.capture(player);
        restart(snapshot);
    }

    public String getPositionTime(long delta) {
        return Util.timeMs(Math.clamp(getPosition() + delta, 0, Math.max(0, getDuration())));
    }

    public long getDuration() {
        return player.getDuration();
    }

    public String getDurationTime() {
        return Util.timeMs(Math.max(0, getDuration()));
    }

    public void setSub(Sub sub) {
        if (sub == null || sub.isEmpty() || isEmpty() || playbackId == 0) return;
        spec.setSub(sub);
        if (!engine.addSubtitle(sub)) restart(PlaybackSnapshot.capture(player));
    }

    public void selectChapter(MediaChapter chapter) {
        player.selectChapter(chapter);
    }

    public void selectEdition(MediaEdition edition) {
        player.selectEdition(edition);
    }

    public void setDanmakuConfig(DanmakuConfig config) {
        callback.onDanmakuConfigChanged(config);
    }

    public void setDanmakuEnabled(boolean enabled) {
        if (danmakuEnabled == enabled) return;
        danmakuEnabled = enabled;
        callback.onDanmakuEnabledChanged(danmakuEnabled);
    }

    public void applySubtitleStyle() {
        if (engine != null) engine.applySubtitleStyle();
    }

    public SecondarySubtitleState getSecondarySubtitleState() {
        return engine == null ? SecondarySubtitleState.EMPTY : engine.getSecondarySubtitleState();
    }

    public void setSecondarySubtitleSelection(@Nullable TrackSelectionOverride selection) {
        if (engine != null) engine.setSecondarySubtitleSelection(selection);
    }

    public void sendDanmaku(String text) {
        callback.onDanmakuSent(text);
    }

    public float setSpeed(float speed) {
        if (!player.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) return getSpeed();
        player.setPlaybackParameters(player.getPlaybackParameters().withSpeed(SpeedSetting.clamp(speed)));
        return getSpeed();
    }

    public float toggleSpeed() {
        return setSpeed(getSpeed() == 1 ? SpeedSetting.getLongPress() : 1);
    }

    public boolean supportsSkipSilence() {
        return effects.supportsSkipSilence();
    }

    public boolean isSkipSilence() {
        return effects.isSkipSilence();
    }

    public void setSkipSilenceEnabled(boolean enabled) {
        effects.setSkipSilenceEnabled(enabled);
    }

    public void setTrack(Track track) {
        TrackUtil.setTrackSelection(player, track);
    }

    public void setVideoSetting(int preset) {
        effects.setVideoSetting(preset);
    }

    public void refreshVideoSetting() {
        effects.refreshVideoSetting();
    }

    public void previewVideoSetting(boolean original) {
        effects.previewVideoSetting(original);
    }

    public void setAudioSetting(int preset) {
        effects.setAudioSetting(preset);
    }

    public void refreshAudioSetting() {
        effects.refreshAudioSetting();
    }

    public void previewAudioSetting(boolean original) {
        effects.previewAudioSetting(original);
    }

    private boolean isMpvEngine() {
        return engine != null && engine.getType() == PlayerEngine.Type.MPV;
    }

    public void play() {
        player.play();
    }

    public void pause() {
        player.pause();
    }

    public void stop() {
        endRequest();
        engine.stop();
    }

    public void clearMediaItems() {
        player.clearMediaItems();
    }

    public boolean isRepeatOne() {
        return player.getRepeatMode() == Player.REPEAT_MODE_ONE;
    }

    public void setRepeatOne(boolean repeat) {
        player.setRepeatMode(repeat ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }

    public void replay(long positionMs) {
        if (positionMs == C.TIME_UNSET) player.seekToDefaultPosition();
        else player.seekTo(positionMs);
        player.play();
    }

    public void seekTo(long time) {
        player.seekTo(time);
    }

    public long getTextOffsetMs() {
        return player.isCommandAvailable(Player.COMMAND_GET_TEXT_OFFSET) ? player.getTextOffsetMs() : 0;
    }

    public void setTextOffsetMs(long offsetMs) {
        if (player.isCommandAvailable(Player.COMMAND_SET_TEXT_OFFSET)) player.setTextOffsetMs(offsetMs);
    }

    public long getAudioOffsetMs() {
        return player.isCommandAvailable(Player.COMMAND_GET_AUDIO_OFFSET) ? player.getAudioOffsetMs() : 0;
    }

    public void setAudioOffsetMs(long offsetMs) {
        if (player.isCommandAvailable(Player.COMMAND_SET_AUDIO_OFFSET)) player.setAudioOffsetMs(offsetMs);
    }

    public void reset() {
        App.removeCallbacks(runnable);
        retry = 0;
    }

    public void clear() {
        endRequest();
        spec = null;
    }

    public boolean preload(PlaySpec spec, long startPositionMs) {
        if (!canPreloadNext() || spec == null || !matchesEngine(spec)) return false;
        pendingPreload = new PendingPreload(spec.checkUa(), Math.max(0, startPositionMs));
        startPreloadIfReady();
        return true;
    }

    public void clearPreload() {
        pendingPreload = null;
        if (engine != null) engine.clearPreload();
    }

    public void bindPlayerView(PlayerView playerView) {
        if (engine != null) engine.bindPlayerView(playerView);
    }

    public void resetTrack() {
        TrackUtil.reset(player);
    }

    public void toggleDecode() {
        setDecode(isHard() ? PlayerEngine.SOFT : PlayerEngine.HARD);
    }

    private void handleDecodeError(PlaybackException e) {
        if (++retry > 1) callback.onError(engine.getErrorMessage(e));
        else retryDecode(isHard() ? PlayerEngine.SOFT : PlayerEngine.HARD);
    }

    private void retryDecode(int decode) {
        PlaybackSnapshot snapshot = PlaybackSnapshot.capture(player);
        setDecode(decode);
        restart(snapshot);
    }

    private void setDecode(int decode) {
        this.decode = decode;
        engine.setDecode(decode);
        callback.onDecodeChanged();
    }

    private boolean isHard() {
        return decode == PlayerEngine.HARD;
    }

    private void onPlayTimeout() {
        if (automaticRecovery) {
            if (recoveryFinished) return;
            if (!monitor.expired() && retryAutomatic(false)) return;
            stop();
            callback.onError(ResUtil.getString(R.string.error_play_timeout));
            return;
        }
        callback.onError(ResUtil.getString(R.string.error_play_timeout));
        stop();
    }

    private AutomaticPlaybackRecovery.Mode currentMode() {
        return new AutomaticPlaybackRecovery.Mode(isMpvEngine(), !isHard());
    }

    private boolean retryAutomatic(boolean decodeError) {
        if (isEmpty()) return false;
        AutomaticPlaybackRecovery.Mode next = recovery.next(currentMode(), PlayerEngineFactory.canUseMpv(spec),
                PlayerEngineFactory.canUseMpvHardware(), decodeError);
        if (next == null) return false;
        PlaybackSnapshot snapshot = PlaybackSnapshot.capture(player);
        recoveryEngine = next.mpv() ? PlayerEngine.Type.MPV : PlayerEngine.Type.EXO;
        decode = next.software() ? PlayerEngine.SOFT : PlayerEngine.HARD;
        // A decoder change may dispatch an event from the failed attempt.
        detachAttempt();
        // A format inferred by one engine must not constrain the next engine.
        spec.setFormat(originalFormat);
        if (engine.getType() == recoveryEngine) engine.setDecode(decode);
        restart(snapshot);
        callback.onDecodeChanged();
        return true;
    }

    private boolean matchesEngine(PlaySpec spec) {
        if (!automaticRecovery || recoveryEngine == null) return PlayerEngineFactory.matches(engine, spec);
        PlayerEngine.Type target = recoveryEngine == PlayerEngine.Type.MPV && !PlayerEngineFactory.canUseMpv(spec) ? PlayerEngine.Type.EXO : recoveryEngine;
        return engine != null && engine.getType() == target && !engine.needsRebuild();
    }

    private void ensureEngine(PlaySpec spec) {
        detachAttempt();
        listener = new AttemptListener();
        if (matchesEngine(spec)) {
            player.addListener(listener);
            return;
        }
        PlayerEngine old = engine;
        if (automaticRecovery) monitor.detach();
        if (automaticRecovery && recoveryEngine != null) {
            if (recoveryEngine == PlayerEngine.Type.MPV && !PlayerEngineFactory.canUseMpv(spec)) recoveryEngine = PlayerEngine.Type.EXO;
            engine = PlayerEngineFactory.create(decode, recoveryEngine, listener);
        } else engine = PlayerEngineFactory.create(decode, spec, listener);
        videoSize = null;
        setPlayer(engine.getPlayer());
        old.release();
    }

    public void browse(PlaySpec spec, long startPositionMs) {
        setAutomaticRecovery(false);
        reset();
        start(spec, Constant.TIMEOUT_PLAY, startPositionMs);
    }

    public void start(PlaySpec spec, long timeout) {
        start(spec, timeout, C.TIME_UNSET);
    }

    private void detachAttempt() {
        App.removeCallbacks(runnable);
        if (listener != null && player != null) player.removeListener(listener);
        listener = null;
        pendingPreload = null;
    }

    private void endRequest() {
        playbackId = 0;
        detachAttempt();
        monitor.stop();
        stopParse();
        recoveryFinished = true;
        recovery.reset();
    }

    private void beginRequest(PlaySpec next) {
        endRequest();
        spec = next;
        originalFormat = next.getFormat();
        recoveryFinished = false;
        playbackId = ++sequence;
        if (!automaticRecovery) return;
        recoveryEngine = PlayerEngine.Type.EXO;
        if (isMpvEngine()) decode = PlayerEngine.HARD; // The next request starts on a new Exo instance.
        else if (!isHard()) setDecode(PlayerEngine.HARD);
    }

    public void start(PlaySpec spec, long timeout, long startPositionMs) {
        beginRequest(spec);
        setMediaItem(timeout, startPositionMs, null);
    }

    public void parse(String key, Result result, boolean useParse, MediaMetadata metadata) {
        parse(key, result, useParse, metadata, C.TIME_UNSET);
    }

    public void parse(String key, Result result, boolean useParse, MediaMetadata metadata, long startPositionMs) {
        beginRequest(PlaySpec.fromParse(result, key, metadata));
        pendingStartPositionMs = startPositionMs;
        parseJob = ParseJob.create(this).start(result, useParse);
    }

    private void stopParse() {
        if (parseJob != null) parseJob.stop();
        parseJob = null;
        pendingStartPositionMs = C.TIME_UNSET;
    }

    private void setMediaItem(long timeout, long startPositionMs, @Nullable PlaybackSnapshot snapshot) {
        if (playbackId == 0 || spec == null || spec.getUrl() == null) return;
        if (automaticRecovery) {
            recovery.setPosition(startPositionMs);
            monitor.beginRound();
        }
        ensureEngine(spec.checkUa());
        initTrack = false;
        if (automaticRecovery) monitor.beginAttempt(engine, spec.getDrm() == null);
        Player.Listener attempt = listener;
        engine.start(spec, startPositionMs, snapshot == null || snapshot.playWhenReady());
        if (listener != attempt) return;
        if (snapshot != null) snapshot.restore(player);
        notifyDanmakuSourceChanged();
        if (!automaticRecovery) App.post(runnable, timeout);
        callback.onPrepare();
    }

    private void restart(PlaybackSnapshot snapshot) {
        long position = automaticRecovery ? recovery.resumePosition(snapshot.positionMs()) : snapshot.positionMs();
        setMediaItem(Constant.TIMEOUT_PLAY, position, snapshot);
    }

    private void startPreloadIfReady() {
        PendingPreload preload = pendingPreload;
        if (preload == null || player.getPlaybackState() != Player.STATE_READY) return;
        pendingPreload = null;
        if (!canPreloadNext()) return;
        engine.preload(preload.spec(), preload.startPositionMs());
    }

    @Nullable
    public Uri getSelectedDanmakuUri() {
        Danmaku item = spec != null ? spec.getSelectedDanmaku() : null;
        return item == null ? null : item.getUri();
    }

    public void setDanmaku(Danmaku item) {
        if (spec == null) return;
        spec.selectDanmaku(item);
        notifyDanmakuSourceChanged();
    }

    public void toggleDanmaku(Danmaku item) {
        if (spec == null) return;
        spec.toggleDanmaku(item);
        notifyDanmakuSourceChanged();
    }

    public void addDanmaku(Danmaku item) {
        if (spec != null) spec.addDanmaku(item);
    }

    @Override
    public void onParseSuccess(Map<String, String> headers, String url, String from) {
        if (parseJob == null || playbackId == 0) return;
        parseJob = null;
        if (!TextUtils.isEmpty(from)) TvCore.host().show(ResUtil.getString(R.string.parse_from, from));
        spec.setHeaders(headers);
        if (headers != null) spec.getHeaders().keySet().removeIf(HttpHeaders.RANGE::equalsIgnoreCase);
        spec.setUrl(url);
        long position = pendingStartPositionMs;
        pendingStartPositionMs = C.TIME_UNSET;
        setMediaItem(Constant.TIMEOUT_PLAY, position, null);
    }

    @Override
    public void onParseError() {
        if (parseJob == null || playbackId == 0) return;
        parseJob = null;
        pendingStartPositionMs = C.TIME_UNSET;
        callback.onError(ResUtil.getString(R.string.error_play_parse));
    }

    public interface Callback {

        void onPrepare();

        void onTracksChanged();

        void onDecodeChanged();

        void onMediaOptionsChanged();

        void onError(String msg);

        void onPlayerRebuild(Player newPlayer);

        void onDanmakuSourceChanged(@Nullable Uri uri);

        void onDanmakuConfigChanged(DanmakuConfig config);

        void onDanmakuEnabledChanged(boolean enabled);

        void onDanmakuSent(String text);
    }

    private record PendingPreload(PlaySpec spec, long startPositionMs) {
    }

    private record PlaybackSnapshot(long positionMs, boolean playWhenReady, PlaybackParameters playbackParameters, int repeatMode, float volume, long audioOffsetMs, long textOffsetMs) {

        private static PlaybackSnapshot capture(Player player) {
            float volume = player.isCommandAvailable(Player.COMMAND_GET_VOLUME) ? player.getVolume() : Float.NaN;
            long audioOffsetMs = player.isCommandAvailable(Player.COMMAND_GET_AUDIO_OFFSET) ? player.getAudioOffsetMs() : C.TIME_UNSET;
            long textOffsetMs = player.isCommandAvailable(Player.COMMAND_GET_TEXT_OFFSET) ? player.getTextOffsetMs() : C.TIME_UNSET;
            return new PlaybackSnapshot(player.getCurrentPosition(), player.getPlayWhenReady(), player.getPlaybackParameters(), player.getRepeatMode(), volume, audioOffsetMs, textOffsetMs);
        }

        private void restore(Player player) {
            if (player.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) player.setPlaybackParameters(playbackParameters);
            if (player.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE)) player.setRepeatMode(repeatMode);
            if (!Float.isNaN(volume) && player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) player.setVolume(volume);
            if (audioOffsetMs != C.TIME_UNSET && player.isCommandAvailable(Player.COMMAND_SET_AUDIO_OFFSET)) player.setAudioOffsetMs(audioOffsetMs);
            if (textOffsetMs != C.TIME_UNSET && player.isCommandAvailable(Player.COMMAND_SET_TEXT_OFFSET)) player.setTextOffsetMs(textOffsetMs);
            if (player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) player.setPlayWhenReady(playWhenReady);
        }
    }

    private boolean isNetworkFailure(PlaybackException failure) {
        // MpvErrorMapper uses IO_UNSPECIFIED for remote load failures without a Java cause.
        // It reports unknown containers separately as PARSING_CONTAINER_UNSUPPORTED.
        if (isMpvEngine() && failure.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED) return true;
        // Some adapters wrap network failures as a generic IO error.
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
                    || cause instanceof java.net.UnknownHostException || cause instanceof java.net.SocketException
                    || cause instanceof java.net.SocketTimeoutException || cause instanceof javax.net.ssl.SSLException) return true;
        }
        return false;
    }

    // Media3 callbacks can outlive a decoder or an episode, even when both use the same URL.
    private final class AttemptListener implements Player.Listener {

        @Override
        public void onPlaybackStateChanged(int state) {
            if (listener != this) return;
            if (state == Player.STATE_READY || state == Player.STATE_ENDED) App.removeCallbacks(runnable);
            if (state == Player.STATE_READY) startPreloadIfReady();
        }

        @Override
        public void onPositionDiscontinuity(@NonNull Player.PositionInfo previous, @NonNull Player.PositionInfo current, int reason) {
            if (listener != this) return;
            if (automaticRecovery && (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                    || reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION)) {
                recovery.setPosition(current.positionMs);
            }
        }

        @Override
        public void onVideoSizeChanged(@NonNull VideoSize size) {
            if (listener == this) videoSize = size;
        }

        @Override
        public void onTracksChanged(@NonNull Tracks tracks) {
            if (listener != this || tracks.isEmpty() || initTrack) return;
            initTrack = true;
            TrackUtil.setTrackSelection(player, Track.find(getKey()));
            callback.onTracksChanged();
        }

        @Override
        public void onMediaChaptersChanged(@NonNull List<MediaChapter> chapters) {
            if (listener == this) callback.onMediaOptionsChanged();
        }

        @Override
        public void onMediaEditionsChanged(@NonNull List<MediaEdition> editions) {
            if (listener == this) callback.onMediaOptionsChanged();
        }

        @Override
        public void onPlayerError(@NonNull PlaybackException e) {
            if (listener != this || spec == null) return;
            if (automaticRecovery && recoveryFinished) return;
            if (automaticRecovery && (monitor.expired() || isNetworkFailure(e))) {
                monitor.stop();
                recoveryFinished = true;
                callback.onError(engine.getErrorMessage(e));
                return;
            }
            boolean decodeError = switch (e.errorCode) {
                case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                     PlaybackException.ERROR_CODE_DECODING_FAILED, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                     PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES, PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
                     PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
                     PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED, PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED -> true;
                default -> false;
            };
            boolean formatError = switch (e.errorCode) {
                case PlaybackException.ERROR_CODE_IO_UNSPECIFIED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                     PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                     PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> true;
                default -> false;
            };
            if (automaticRecovery && (decodeError || formatError || e.errorCode == PlaybackException.ERROR_CODE_TIMEOUT)) {
                if (formatError && recovery.retryFormat(currentMode())) {
                    PlaybackSnapshot snapshot = PlaybackSnapshot.capture(player);
                    detachAttempt();
                    listener = new AttemptListener();
                    player.addListener(listener);
                    monitor.beginAttempt(engine, spec.getDrm() == null);
                    long position = recovery.resumePosition(snapshot.positionMs());
                    if (engine.handleError(e, position) == PlayerEngine.ErrorAction.RECOVERED) {
                        snapshot.restore(player);
                        App.removeCallbacks(runnable);
                        notifyDanmakuSourceChanged();
                        return;
                    }
                }
                App.removeCallbacks(runnable);
                if (!retryAutomatic(decodeError)) {
                    monitor.stop();
                    recoveryFinished = true;
                    callback.onError(engine.getErrorMessage(e));
                }
                return;
            }
            PlayerEngine.ErrorAction action = engine.handleError(e, player.getCurrentPosition());
            if (action != PlayerEngine.ErrorAction.RECOVERED) App.removeCallbacks(runnable);
            switch (action) {
                case DECODE -> handleDecodeError(e);
                case RECOVERED -> notifyDanmakuSourceChanged();
                case FATAL -> {
                    if (automaticRecovery) monitor.stop();
                    if (automaticRecovery) recoveryFinished = true;
                    callback.onError(engine.getErrorMessage(e));
                }
            }
        }
    }
}
