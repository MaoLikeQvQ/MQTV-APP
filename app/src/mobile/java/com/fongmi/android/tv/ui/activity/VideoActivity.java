package com.fongmi.android.tv.ui.activity;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.media.AudioManager;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.C;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.ui.PlayerSeekView;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.transition.ChangeBounds;
import androidx.transition.TransitionManager;
import androidx.viewbinding.ViewBinding;

import com.bumptech.glide.request.transition.Transition;
import com.google.android.flexbox.FlexboxLayoutManager;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.playback.PlaybackSources;
import com.fongmi.android.tv.search.AllSourcesSearch;
import com.fongmi.android.tv.search.SearchSession;
import com.fongmi.android.tv.search.SearchCoordinator;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.DanmakuApi;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Danmaku;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.ActivityVideoBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.CastEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.CustomTarget;
import com.fongmi.android.tv.model.VideoViewModel;
import com.fongmi.android.tv.playback.PlaybackAction;
import com.fongmi.android.tv.playback.PlaybackIntent;
import com.fongmi.android.tv.playback.PlaybackOrientation;
import com.fongmi.android.tv.playback.PlaybackReset;
import com.fongmi.android.tv.playback.PlaybackResult;
import com.fongmi.android.tv.playback.vod.VodDetailResult;
import com.fongmi.android.tv.playback.vod.VodPlayRequest;
import com.fongmi.android.tv.playback.vod.VodPlaybackController;
import com.fongmi.android.tv.playback.vod.VodPlaybackHost;
import com.fongmi.android.tv.playback.vod.VodPlaybackMedia;
import com.fongmi.android.tv.player.media.PlaySpec;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.setting.DanmakuSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.SpeedSetting;
import com.fongmi.android.tv.ui.adapter.EpisodeAdapter;
import com.fongmi.android.tv.ui.adapter.FlagAdapter;
import com.fongmi.android.tv.ui.adapter.QualityAdapter;
import com.fongmi.android.tv.ui.adapter.QuickAdapter;
import com.fongmi.android.tv.ui.base.ViewType;
import com.fongmi.android.tv.ui.custom.CustomKeyDown;
import com.fongmi.android.tv.ui.custom.CustomMovement;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.dialog.CastDialog;
import com.fongmi.android.tv.ui.dialog.ChapterDialog;
import com.fongmi.android.tv.ui.dialog.ControlDialog;
import com.fongmi.android.tv.ui.dialog.DanmakuDialog;
import com.fongmi.android.tv.ui.dialog.EditionDialog;
import com.fongmi.android.tv.ui.dialog.EpisodeGridDialog;
import com.fongmi.android.tv.ui.dialog.EpisodeListDialog;
import com.fongmi.android.tv.ui.dialog.InfoDialog;
import com.fongmi.android.tv.ui.dialog.ParseDialog;
import com.fongmi.android.tv.ui.dialog.ReceiveDialog;
import com.fongmi.android.tv.ui.dialog.SpeedSettingDialog;
import com.fongmi.android.tv.ui.dialog.TrackDialog;
import com.fongmi.android.tv.utils.Clock;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PiP;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Sniffer;
import com.fongmi.android.tv.utils.Timer;
import com.fongmi.android.tv.utils.Traffic;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.webui.NativePlayerControls;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Objects;

public class VideoActivity extends PlaybackActivity implements Clock.Callback, CustomKeyDown.Listener, ControlDialog.Listener, ParseDialog.Listener, VodPlaybackHost, FlagAdapter.OnClickListener, EpisodeAdapter.OnClickListener, QualityAdapter.OnClickListener, QuickAdapter.OnClickListener, CastDialog.Listener, InfoDialog.Listener {

    @Override
    protected boolean customWall() { return false; }

    @Override
    protected boolean lightSystemBars() { return true; }

    private final com.fongmi.android.tv.webui.ReactPlayerSearch mReactSearch = new com.fongmi.android.tv.webui.ReactPlayerSearch(this::player);
    private final com.fongmi.android.tv.webui.ReactPlayerFiles mReactFiles = new com.fongmi.android.tv.webui.ReactPlayerFiles(this, this::player);
    private boolean mReactCastStarted;
    private String mReactCastStatus = "";
    private Result mReactQuality = Result.empty();
    private ActivityVideoBinding mBinding;
    private boolean mDescriptionExpanded;
    private VideoViewModel mViewModel;
    private VodPlaybackController mVod;
    private com.fongmi.android.tv.quality.PlaybackQualitySession mQuality;
    private Site mQualitySite;
    private boolean mQualityIncognito;

    private long qualityNow() { return android.os.SystemClock.elapsedRealtime(); }

    private void finishQuality(boolean error) {
        if (mQuality == null) return;
        if (error) mQuality.error(qualityNow());
        var sample = mQuality.finish(qualityNow());
        if (!mQualityIncognito && mQualitySite != null)
            com.fongmi.android.tv.quality.ResourceQualityReporter.playback(mQualitySite, sample);
        mQuality = null;
        mQualitySite = null;
    }
    private FlagAdapter mFlagAdapter;
    private EpisodeAdapter mEpisodeAdapter;
    private QualityAdapter mQualityAdapter;
    private QuickAdapter mQuickAdapter;
    private QuickAdapter mSourceDialogAdapter;
    private androidx.appcompat.app.AlertDialog mSourceDialog;
    private final LinkedHashMap<String, Vod> mSourceChoices = new LinkedHashMap<>();
    private AllSourcesSearch mSourceSearch;
    private SearchCoordinator<Vod, RouteDetail> mRouteLoader;
    private boolean mDetailPresented;
    private final java.util.Map<String, List<Flag>> mSourceFlags = new LinkedHashMap<>();
    private final java.util.Map<String, String> mSourceStatus = new LinkedHashMap<>();
    private final java.util.Map<String, Vod> mPendingScanDetails = new LinkedHashMap<>();
    private final java.util.Set<String> mScanningSources = new java.util.HashSet<>();
    private AutoCloseable mWoggDetails;
    private long mScanGeneration;
    private String mScanReadyIdentity = "";
    private String mScanError = "";
    private record RouteDetail(List<Flag> flags, String status) {}
    private ViewGroup.LayoutParams mFrameParams;
    private ValueAnimator mAnimator;
    private CustomKeyDown mKeyDown;
    private Float mGestureSpeed;
    private Drawable mSpeedHintBackground;
    private float mGestureInitial;
    private String mGestureKind = "";
    private String mGestureFeedback = "";
    private Clock mClock;
    private PiP mPiP;
    private Runnable mR1;
    private Runnable mR2;
    private Runnable mR3;
    private Runnable mR4;
    private History mHistory;
    private boolean fullscreen;
    private boolean useParse;
    private boolean rotate;
    private NativePlayerControls mWebControls;
    private NativePlayerControls mDetailControls;
    private android.widget.FrameLayout mDetailHolder;
    private JSONObject mReactViewport;
    private boolean mReactDetailPanel;
    private boolean embeddedReactDetail() {
        return getIntent().getBooleanExtra("reactPlayback", false)
                && getIntent().getBooleanExtra("reactEmbeddedDetail", false) && !SiteApi.PUSH.equals(getKey());
    }
    private void attachReactDetail() {
        if (!embeddedReactDetail() || mDetailControls != null || isFinishing() || isDestroyed()) return;
        mBinding.playbackToolbar.setVisibility(View.GONE);
        mBinding.swipeLayout.setVisibility(View.GONE);
        mBinding.statusBar.setVisibility(View.GONE);
        mBinding.video.setVisibility(View.INVISIBLE);
        mDetailHolder = new android.widget.FrameLayout(this);
        mDetailHolder.setBackgroundColor(android.graphics.Color.rgb(252, 252, 251));
        mBinding.getRoot().addView(mDetailHolder, new RelativeLayout.LayoutParams(-1, -1));
        mBinding.video.bringToFront();
        mDetailControls = NativePlayerControls.attachDetail(this, mDetailHolder, new NativePlayerControls.Host() {
            public JSONObject state() throws JSONException { return webPlayerState(); }
            public void command(JSONObject command) throws JSONException { webPlayerCommand(command); }
            public void ready() { ViewCompat.requestApplyInsets(mBinding.getRoot()); }
            public void unavailable() { Notify.show("影片详情加载失败，请更新系统 WebView 后重试"); finish(); }
        });
        if (mDetailControls != null) mDetailControls.start();
    }
    private void updateReactViewport(JSONObject viewport) throws JSONException {
        if (isFinishing() || isDestroyed()) return;
        mReactViewport = viewport;
        if (!embeddedReactDetail() || isFullscreen() || isInPictureInPictureMode() || mDetailHolder == null) return;
        int hostWidth = mDetailHolder.getWidth(), hostHeight = mDetailHolder.getHeight();
        if (hostWidth <= 0 || hostHeight <= 0) { mDetailHolder.post(() -> { try { updateReactViewport(viewport); } catch (JSONException | IllegalArgumentException ignored) {} }); return; }
        var box = com.fongmi.android.tv.webui.ReactVideoViewport.resolve(viewport.getDouble("x"), viewport.getDouble("y"),
                viewport.getDouble("width"), viewport.getDouble("height"), viewport.getDouble("viewportWidth"), viewport.getDouble("viewportHeight"), hostWidth, hostHeight);
        RelativeLayout.LayoutParams layout = new RelativeLayout.LayoutParams(box.width(), box.height());
        layout.leftMargin = box.x(); layout.topMargin = box.y();
        mBinding.video.setLayoutParams(layout);
        mBinding.video.setClipBounds(new android.graphics.Rect(box.clipLeft(), box.clipTop(), box.clipRight(), box.clipBottom()));
        mBinding.video.setVisibility(box.visible() && !mReactDetailPanel ? View.VISIBLE : View.INVISIBLE);
    }

    private boolean mWebStartupReady;
    private List<QuickAdapter.Route> mWebRoutes = List.of();
    private long mWebRevision;
    private String mWebOptions = "";
    private String mWebError = "";
    private String mWebNetworkSpeed = "";
    private boolean mWebBuffering;
    private int mWebPreviousOrientation;

    public static void push(FragmentActivity activity, String text) {
        Uri uri = UrlUtil.uri(text);
        if (FileChooser.isFileSource(uri)) FileChooser.getFileUri(uri, fileUri -> file(activity, fileUri));
        else start(activity, Sniffer.getUrl(text));
    }

    public static void file(FragmentActivity activity, Uri fileUri) {
        if (fileUri == null || activity.isFinishing() || activity.isDestroyed()) return;
        start(activity, SiteApi.PUSH, fileUri.toString(), FileUtil.getDisplayName(fileUri));
    }

    public static void cast(Activity activity, History history) {
        start(activity, history.getSiteKey(), history.getVodId(), history.getVodName(), history.getVodPic());
    }

    public static void collect(Activity activity, String key, String id, String name, String pic) {
        start(activity, key, id, name, pic, null, true);
    }

    public static void collect(Activity activity, List<Vod> sources) {
        if (sources.isEmpty()) return;
        Vod first = sources.get(0);
        start(activity, first.getSiteKey(), first.getId(), first.getName(), first.getPic(), null, true, sources, false);
    }

    public static void resume(Activity activity, String key, String id, String name, String pic) {
        start(activity, key, id, name, pic, null, false, List.of(), true);
    }

    public static void start(Activity activity, String url) {
        start(activity, SiteApi.PUSH, url, url);
    }

    public static void start(Activity activity, String key, String id, String name) {
        start(activity, key, id, name, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic) {
        start(activity, key, id, name, pic, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark) {
        start(activity, key, id, name, pic, mark, false);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect) {
        start(activity, key, id, name, pic, mark, collect, List.of(), false);
    }

    private static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, List<Vod> sources, boolean restoreSources) {
        Intent intent = new Intent(activity, VideoActivity.class);
        intent.putExtra("collect", collect);
        intent.putExtra("restoreSources", restoreSources);
        intent.putExtra("mark", mark);
        intent.putExtra("name", name);
        intent.putExtra("key", key);
        intent.putExtra("id", id);
        putPic(intent, pic);
        // Transfer only navigation identity; never parcel JARs, ext or episode lists.
        ArrayList<Bundle> choices = new ArrayList<>();
        for (Vod source : sources) {
            Bundle choice = new Bundle();
            choice.putString("key", source.getSiteKey());
            choice.putString("id", source.getId());
            choice.putString("name", source.getName());
            choices.add(choice);
        }
        intent.putParcelableArrayListExtra("playbackChoices", choices);
        activity.startActivity(intent);
    }

    private static void putPic(Intent intent, String pic) {
        intent.removeExtra("pic");
        pic = ImgUtil.cache(pic);
        if (!TextUtils.isEmpty(pic)) intent.putExtra("pic", pic);
    }

    private String getName() {
        return Objects.toString(getIntent().getStringExtra("name"), "");
    }

    private String getPic() {
        return Objects.toString(getIntent().getStringExtra("pic"), "");
    }

    private String getMark() {
        return Objects.toString(getIntent().getStringExtra("mark"), "");
    }

    private String getKey() {
        return Objects.toString(getIntent().getStringExtra("key"), "");
    }

    private String getId() {
        return Objects.toString(getIntent().getStringExtra("id"), "");
    }

    private boolean isSameVideo(Intent intent) {
        String key = Objects.toString(intent.getStringExtra("key"), "");
        String id = Objects.toString(intent.getStringExtra("id"), "");
        return TextUtils.equals(key, getKey()) && TextUtils.equals(id, getId());
    }

    @Override
    public String getHistoryKey() {
        return getKey().concat(AppDatabase.SYMBOL).concat(getId()).concat(AppDatabase.SYMBOL) + VodConfig.getCid();
    }

    private Site getSite() {
        return VodConfig.get().getSite(getKey());
    }

    private int getScale() {
        return mHistory != null && mHistory.getScale() != -1 ? mHistory.getScale() : PlayerSetting.getScale();
    }

    private void setScale(int scale) {
        mVod.setScale(scale);
        mBinding.player.setResizeMode(scale);
        mBinding.control.action.scale.setText(ResUtil.getStringArray(R.array.select_scale)[scale]);
    }

    @Override
    public boolean isFromCollect() {
        return getIntent().getBooleanExtra("collect", false);
    }

    private boolean isAutoRotate() {
        return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
    }

    private boolean isLand() {
        return mBinding.getRoot().getTag().equals("land");
    }

    private boolean isPort() {
        return mBinding.getRoot().getTag().equals("port");
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityVideoBinding.inflate(getLayoutInflater());
    }

    @Override
    protected PlaybackService.NavigationCallback getNavigationCallback() {
        return mNavigationCallback;
    }

    @Override
    protected PlayerView getPlayerView() {
        return mBinding.player;
    }

    @Override
    protected PlayerSeekView getSeekView() {
        return mBinding.control.seek;
    }

    @Override
    protected void onServiceConnected() {
        mVod.onPlaybackServiceReady();
        checkLand();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (TextUtils.isEmpty(intent.getStringExtra("id"))) return;
        if (isSameVideo(intent)) {
            setIntent(intent);
            readSourceChoices(false);
            refreshWoggDetail(getKey(), getId());
            return;
        }
        mBinding.swipeLayout.setRefreshing(true);
        saveHistory(true);
        mVod.reset();
        setIntent(intent);
        readSourceChoices();
        updateNavigationKey();
        checkControl();
        setOrient();
        checkId();
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        ViewCompat.setOnApplyWindowInsetsListener(mBinding.getRoot(), (v, insets) -> setStatusBar(insets));
        mKeyDown = CustomKeyDown.create(this, mBinding.player);
        mKeyDown.setVodGestureSides();
        mFrameParams = mBinding.video.getLayoutParams();
        updatePlaybackLayout();
        mBinding.progressLayout.showContent();
        mBinding.name.setText(getName());
        mBinding.swipeLayout.setEnabled(false);
        mClock = Clock.create();
        mR1 = this::hideControl;
        mR2 = this::setTraffic;
        mR3 = this::setOrient;
        mR4 = this::showEmpty;
        mPiP = new PiP();
        checkDanmakuImg();
        setRecyclerView();
        setVideoView();
        setViewModel();
        readSourceChoices();
        showProgress();
        setAnimator();
        checkId();
        if (embeddedReactDetail()) {
            mBinding.playbackToolbar.setVisibility(View.GONE);
            mBinding.swipeLayout.setVisibility(View.GONE);
            mBinding.statusBar.setVisibility(View.GONE);
            mBinding.video.setVisibility(View.INVISIBLE);
        }
        if (getIntent().getBooleanExtra("reactPlayback", false) && !embeddedReactDetail()) mBinding.video.post(() -> { if (!isFullscreen()) enterFullscreen(); });
        NativePlayerControls.prepare(this, () -> {
            if (isFinishing() || isDestroyed()) return;
            mWebStartupReady = true;
            if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) attachWebControls();
        });
    }

    private void attachWebControls() {
        if (!mWebStartupReady || mWebControls != null || isFinishing() || isDestroyed()) return;
        mWebControls = NativePlayerControls.attach(this, mBinding.video, new NativePlayerControls.Host() {
            @Override public JSONObject state() throws JSONException { return webPlayerState(); }
            @Override public void command(JSONObject command) throws JSONException { webPlayerCommand(command); }
            @Override public void ready() {
                mBinding.control.getRoot().setVisibility(View.GONE);
                mBinding.playbackTouch.setVisibility(View.GONE);
                mBinding.progress.getRoot().setVisibility(View.GONE);
                mBinding.widget.error.setVisibility(View.GONE);
            }
            @Override public void unavailable() {
                if (getIntent().getBooleanExtra("reactPlayback", false)) {
                    Notify.show("播放界面加载失败，请更新系统 WebView 后重试");
                    finish();
                    return;
                }
                endWebGesture();
                mBinding.playbackTouch.setVisibility(View.VISIBLE);
                if (mWebBuffering) showProgress();
                if (!mWebError.isEmpty()) showError(mWebError);
                showControl();
            }
        });
        if (mWebControls != null) mWebControls.start();
        attachReactDetail();
    }

    private boolean webControlsActive() { return mWebControls != null && mWebControls.active(); }

    private JSONArray reactCastDevices() throws JSONException {
        JSONArray result = new JSONArray();
        if (mReactCastStarted) for (com.fongmi.android.tv.bean.Device item : com.fongmi.android.tv.dlna.DLNACastManager.get().getRegistered())
            result.put(new JSONObject().put("id", item.getUuid()).put("name", item.getName()).put("selected", false).put("enabled", true));
        return result;
    }

    private JSONArray reactQualityOptions() throws JSONException {
        JSONArray result = new JSONArray();
        for (int i = 0; i < mReactQuality.getUrl().getValues().size(); i++) result.put(new JSONObject()
                .put("id", "quality:" + i + ":" + com.github.catvod.utils.Util.base64(mReactQuality.getUrl().n(i)))
                .put("name", mReactQuality.getUrl().n(i)).put("selected", mReactQuality.getUrl().getPosition() == i).put("enabled", true));
        return result;
    }

    private JSONObject webPlayerState() throws JSONException {
        boolean connected = service() != null && controller() != null && isBindingOwner();
        String flag = mFlagAdapter.getItemCount() == 0 ? "" : mFlagAdapter.get(mFlagAdapter.getPosition()).getFlag();
        JSONArray sources = new JSONArray();
        for (int i = 0; i < mWebRoutes.size(); i++) {
            QuickAdapter.Route route = mWebRoutes.get(i);
            String name = route.source().getSiteName().replaceAll("[\\s\\p{Z}]+", "");
            if (name.isEmpty()) name = "当前来源";
            name = name.substring(0, name.offsetByCodePoints(0, Math.min(4, name.codePointCount(0, name.length()))));
            boolean selected = route.flag() != null && route.source().getSiteKey().equals(getKey())
                    && route.source().getId().equals(getId()) && route.flag().getFlag().equals(flag);
            sources.put(new JSONObject().put("id", "line:" + i).put("name", name + " · 线路" + route.line())
                    .put("netdisk", QuickAdapter.isNetdisk(route)).put("selected", selected).put("enabled", route.flag() != null || !"加载中".equals(route.status())));
        }
        JSONArray episodes = new JSONArray();
        String episodeTitle = "";
        for (int i = 0; i < mEpisodeAdapter.getItemCount(); i++) {
            Episode item = mEpisodeAdapter.getItems().get(i);
            if (item.isSelected()) episodeTitle = item.getName();
            episodes.put(new JSONObject().put("id", "episode:" + i).put("name", item.getName()).put("selected", item.isSelected()));
        }
        // List commands carry this revision so an old drawer cannot select an index
        // that now belongs to a different source or episode list.
        String options = getKey() + ":" + getId() + ":" + flag + sources + episodes;
        if (!options.equals(mWebOptions)) { mWebOptions = options; mWebRevision++; }
        long duration = connected ? Math.max(0, player().getDuration()) : 0;
        String title = getName().startsWith("http://") || getName().startsWith("https://") ? "视频播放" : getName();
        return new JSONObject().put("revision", mWebRevision).put("title", title)
                .put("detail", new JSONObject().put("remark", mBinding.remark.getText().toString()).put("content", mBinding.content.getText().toString())
                        .put("favorite", Keep.find(getHistoryKey()) != null).put("scanning", !mScanningSources.isEmpty()).put("scanError", mScanError).put("deviceProfile", getIntent().getStringExtra("reactDeviceProfile") != null ? getIntent().getStringExtra("reactDeviceProfile") : getResources().getConfiguration().smallestScreenWidthDp >= 600 ? "tablet" : "phone")).put("episodeTitle", episodeTitle)
                .put("playing", connected && player().isPlaying()).put("positionMs", connected ? Math.max(0, player().getPosition()) : 0)
                .put("playWhenReady", connected && controller().getPlayWhenReady())
                .put("durationMs", duration).put("speed", connected ? player().getSpeed() : 1)
                .put("fullscreen", isFullscreen()).put("buffering", mWebBuffering || connected && isBuffering()).put("error", mWebError)
                .put("networkSpeed", mWebNetworkSpeed).put("gestureFeedback", mGestureFeedback).put("gestureSpeedActive", mGestureSpeed != null)
                .put("canSeek", connected && duration > 0 && controller().isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
                .put("canPrevious", connected && !mEpisodeAdapter.isEmpty() && mEpisodeAdapter.getPosition() > 0)
                .put("canNext", connected && !mEpisodeAdapter.isEmpty() && mEpisodeAdapter.getPosition() < mEpisodeAdapter.getItemCount() - 1)
                .put("sources", sources).put("episodes", episodes)
                .put("castDevices", reactCastDevices()).put("castSupported", true).put("castStatus", mReactCastStatus)
                .put("tracks", connected ? com.fongmi.android.tv.webui.ReactPlayerTracks.snapshot(player()) : new JSONArray())
                .put("search", mReactSearch.snapshot())
                .put("options", connected ? com.fongmi.android.tv.webui.ReactPlayerOptions.snapshot(player()).put("qualities", reactQualityOptions()) : new JSONObject())
                .put("scaleName", ResUtil.getStringArray(R.array.select_scale)[getScale()])
                .put("openingMs", mHistory == null ? 0 : Math.max(0, mHistory.getOpening()))
                .put("endingMs", mHistory == null ? 0 : Math.max(0, mHistory.getEnding()));
    }

    private void webPlayerCommand(JSONObject command) throws JSONException {
        String actionName = command.getString("action");
        if (actionName.equals("detailBack")) { if (isFullscreen()) exitFullscreen(); else finish(); return; }
        if (actionName.equals("viewport")) { updateReactViewport(command); return; }
        if (actionName.equals("detailPanel")) {
            mReactDetailPanel = command.getBoolean("open");
            if (mReactDetailPanel) mBinding.video.setVisibility(View.INVISIBLE);
            else if (mReactViewport != null) updateReactViewport(mReactViewport);
            return;
        }
        if (service() == null || controller() == null || !isBindingOwner()) return;
        switch (command.getString("action")) {
            case "favorite" -> onKeep();
            case "play" -> { if (!player().isPlaying()) checkPlay(); }
            case "pause" -> onPaused();
            case "previous" -> { if (!mEpisodeAdapter.isEmpty() && mEpisodeAdapter.getPosition() > 0) checkPrev(); }
            case "next" -> { if (!mEpisodeAdapter.isEmpty() && mEpisodeAdapter.getPosition() < mEpisodeAdapter.getItemCount() - 1) checkNext(); }
            case "seek" -> {
                double value = command.getDouble("value");
                long duration = player().getDuration();
                if (!Double.isFinite(value) || value < 0 || duration <= 0 || !controller().isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return;
                if (mQuality != null) mQuality.seek(qualityNow());
                controller().seekTo((long) Math.min(value, duration));
            }
            case "speed" -> {
                double value = command.getDouble("value");
                if (!Double.isFinite(value) || value < .5 || value > 2) return;
                SpeedSetting.putPlayback(player().setSpeed((float) value));
            }
            case "gestureSpeedStart" -> {
                if (player().isPlaying() && mGestureSpeed == null) {
                    mGestureSpeed = player().getSpeed();
                    player().setSpeed(2.0f);
                    mGestureFeedback = "2× 倍速播放中";
                }
            }
            case "gestureAdjust" -> {
                String kind = command.getString("kind");
                double delta = command.getDouble("delta");
                if (!Double.isFinite(delta) || Math.abs(delta) > 2 || !(kind.equals("volume") || kind.equals("brightness"))) return;
                AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (!kind.equals(mGestureKind)) {
                    mGestureKind = kind;
                    mGestureInitial = kind.equals("volume") ? (float) audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : Util.getBrightness(this);
                }
                float value = Math.max(0f, Math.min(1f, mGestureInitial + (float) delta));
                if (kind.equals("volume")) audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(value * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
                else {
                    android.view.WindowManager.LayoutParams attrs = getWindow().getAttributes();
                    attrs.screenBrightness = value;
                    getWindow().setAttributes(attrs);
                }
                mGestureFeedback = (kind.equals("volume") ? "音量 " : "亮度 ") + Math.round(value * 100) + "%";
            }
            case "gestureEnd" -> endWebGesture();
            case "fullscreen" -> { if (!isFullscreen()) enterFullscreen(); }
            case "exitFullscreen" -> { if (isFullscreen()) exitFullscreen(); }
            case "castDiscover" -> {
                mReactCastStarted = true;
                mReactCastStatus = "正在发现局域网投屏设备";
                com.fongmi.android.tv.dlna.DLNACastManager.get().init(this);
                com.fongmi.android.tv.dlna.DLNACastManager.get().search();
            }
            case "cast" -> {
                if (!mReactCastStarted) return;
                String identity = command.getString("id");
                com.fongmi.android.tv.bean.Device target = com.fongmi.android.tv.dlna.DLNACastManager.get().getRegistered().stream().filter(item -> identity.equals(item.getUuid())).findFirst().orElse(null);
                if (target == null) { mReactCastStatus = "设备已离线，请重新发现"; return; }
                mReactCastStatus = "正在连接 " + target.getName();
                var video = com.fongmi.android.tv.bean.CastVideo.create(player(), player().getPosition());
                new com.fongmi.android.tv.dlna.DLNACast(video, () -> { mReactCastStatus = "投屏已开始"; onCasted(); }, error -> mReactCastStatus = "投屏失败：" + error).cast(target);
            }
            case "subtitleSearch" -> mReactSearch.search("subtitle", command.getString("keyword"));
            case "danmakuSearch" -> mReactSearch.search("danmaku", command.getString("keyword"));
            case "searchSelect" -> mReactSearch.select(command.getString("id"));
            case "chooseSubtitle" -> mReactFiles.chooseSubtitle();
            case "chooseDanmaku" -> mReactFiles.chooseDanmaku();
            case "danmakuVisible" -> { boolean enabled = command.getBoolean("enabled"); DanmakuSetting.putShow(enabled); player().setDanmakuEnabled(enabled); }
            case "danmaku", "chapter", "edition", "parse" -> com.fongmi.android.tv.webui.ReactPlayerOptions.select(player(), command.getString("action"), command.getString("id"), this::onParse);
            case "quality" -> {
                String identity = command.getString("id");
                JSONArray options = reactQualityOptions();
                for (int i = 0; i < options.length(); i++) if (identity.equals(options.getJSONObject(i).getString("id"))) {
                    mReactQuality.getUrl().set(i);
                    mVod.selectQuality(mReactQuality);
                    break;
                }
            }
            case "engine" -> { int value = command.getInt("value"); if (value == 0 || value == 1) player().setEngine(value); }
            case "decode" -> player().toggleDecode();
            case "replay" -> mVod.replay();
            case "refresh" -> mVod.refresh();
            case "track" -> com.fongmi.android.tv.webui.ReactPlayerTracks.select(player(), command.getString("id"));
            case "scale" -> onScale();
            case "opening" -> { if (mHistory != null) onOpening(); }
            case "ending" -> { if (mHistory != null) onEnding(); }
            case "resetOpening" -> { if (mHistory != null) onOpeningReset(); }
            case "resetEnding" -> { if (mHistory != null) onEndingReset(); }
            case "episode", "source" -> {
                webPlayerState();
                if (command.getLong("revision") != mWebRevision) return;
                String action = command.getString("action"), id = command.getString("id");
                String prefix = "episode".equals(action) ? "episode:" : "line:";
                if (!id.startsWith(prefix)) return;
                int index;
                try { index = Integer.parseInt(id.substring(prefix.length())); }
                catch (NumberFormatException invalid) { return; }
                if (index < 0) return;
                if ("episode".equals(action) && index < mEpisodeAdapter.getItemCount()) mVod.selectEpisode(mEpisodeAdapter.getItems().get(index));
                else if ("source".equals(action) && index < mWebRoutes.size()) onRouteClick(mWebRoutes.get(index));
            }
        }
    }

    private void endWebGesture() {
        if (mGestureSpeed != null && service() != null && controller() != null && isBindingOwner()) player().setSpeed(mGestureSpeed);
        if (mSpeedHintBackground != null) PlaybackAction.hideSpeedHint(mBinding.widget.message);
        restoreSpeedHintBackground();
        mGestureSpeed = null;
        mGestureKind = "";
        mGestureFeedback = "";
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    protected void initEvent() {
        mBinding.playbackBack.setOnClickListener(view -> onBackInvoked());
        mBinding.switchPlay.setOnClickListener(view -> switchPlayback());
        mBinding.name.setOnClickListener(view -> onName());
        mBinding.more.setOnClickListener(view -> onMore());
        mBinding.sourceMore.setOnClickListener(view -> showSourceDialog());
        mBinding.actor.setOnClickListener(view -> onActor());
        mBinding.contentToggle.setOnClickListener(view -> onContent());
        mBinding.reverse.setOnClickListener(view -> onReverse());
        mBinding.director.setOnClickListener(view -> onDirector());
        mBinding.name.setOnLongClickListener(view -> onChange());
        mBinding.content.setOnLongClickListener(view -> onCopy());
        mBinding.control.back.setOnClickListener(view -> onBack());
        mBinding.control.fullscreen.setOnClickListener(view -> {
            if (isFullscreen()) exitFullscreen();
            else enterFullscreen();
        });
        mBinding.control.cast.setOnClickListener(view -> onCast());
        mBinding.control.info.setOnClickListener(view -> onInfo());
        mBinding.control.keep.setOnClickListener(view -> onKeep());
        mBinding.control.play.setOnClickListener(view -> checkPlay());
        mBinding.control.next.setOnClickListener(view -> checkNext());
        mBinding.control.prev.setOnClickListener(view -> checkPrev());
        mBinding.control.setting.setOnClickListener(view -> onSetting());
        mBinding.control.title.setOnLongClickListener(view -> onChange());
        mBinding.control.right.lock.setOnClickListener(view -> onLock());
        mBinding.control.right.rotate.setOnClickListener(view -> onRotate());
        mBinding.control.danmaku.setOnClickListener(view -> onDanmakuShow());
        mBinding.control.action.text.setOnClickListener(this::onTrack);
        mBinding.control.action.audio.setOnClickListener(this::onTrack);
        mBinding.control.action.video.setOnClickListener(this::onTrack);
        mBinding.control.action.scale.setOnClickListener(view -> onScale());
        mBinding.control.action.speed.setOnClickListener(view -> onSpeed());
        mBinding.control.action.reset.setOnClickListener(view -> onReset());
        mBinding.control.action.replay.setOnClickListener(view -> onReplay());
        mBinding.control.action.parse.setOnClickListener(view -> onParse());
        mBinding.control.action.ending.setOnClickListener(view -> onEnding());
        mBinding.control.action.repeat.setOnClickListener(view -> onRepeat());
        mBinding.control.action.opening.setOnClickListener(view -> onOpening());
        mBinding.control.action.danmaku.setOnClickListener(view -> onDanmaku());
        mBinding.control.action.edition.setOnClickListener(view -> onEdition());
        mBinding.control.action.chapter.setOnClickListener(view -> onChapter());
        mBinding.control.action.episodes.setOnClickListener(view -> onEpisodes());
        mBinding.control.action.speed.setOnLongClickListener(view -> onSpeedLong());
        mBinding.control.action.ending.setOnLongClickListener(view -> onEndingReset());
        mBinding.control.action.opening.setOnLongClickListener(view -> onOpeningReset());
        mBinding.playbackTouch.setOnTouchListener((view, event) -> mKeyDown.onTouchEvent(event));
        mBinding.control.getRoot().setOnTouchListener((view, event) -> mKeyDown.onTouchEvent(event));
        mBinding.control.action.getRoot().setOnTouchListener(this::onActionTouch);
        mBinding.swipeLayout.setOnRefreshListener(this::onSwipeRefresh);
    }

    private WindowInsetsCompat setStatusBar(WindowInsetsCompat insets) {
        if (embeddedReactDetail()) {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            mBinding.getRoot().setPadding(isFullscreen() ? 0 : safe.left, isFullscreen() ? 0 : safe.top, isFullscreen() ? 0 : safe.right, isFullscreen() ? 0 : safe.bottom);
            return insets;
        }
        int top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
        ViewGroup.LayoutParams lp = mBinding.statusBar.getLayoutParams();
        lp.height = top;
        mBinding.statusBar.setLayoutParams(lp);
        androidx.core.graphics.Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        // Fullscreen video fills the window; cutout clearance belongs to the controls only.
        if (isFullscreen() || isInPictureInPictureMode()) mBinding.getRoot().setPadding(0, 0, 0, 0);
        else mBinding.getRoot().setPadding(safe.left, 0, safe.right, safe.bottom);
        return insets;
    }

    private void updatePlaybackLayout() {
        if (embeddedReactDetail()) {
            if (mDetailHolder != null) mDetailHolder.post(() -> { if (mReactViewport != null) try { updateReactViewport(mReactViewport); } catch (JSONException | IllegalArgumentException ignored) {} });
            return;
        }
        if (isFullscreen() || isInPictureInPictureMode()) return;
        int width = getResources().getConfiguration().screenWidthDp;
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE || width >= 720;
        mBinding.getRoot().setTag(wide ? "land" : "port");
        int gap = ResUtil.dp2px(wide ? 16 : 12);
        RelativeLayout.LayoutParams panel = new RelativeLayout.LayoutParams(wide ? ResUtil.dp2px(Math.min(340, width * 2 / 5)) : -1, -1);
        panel.addRule(RelativeLayout.BELOW, wide ? R.id.playbackToolbar : R.id.video);
        if (wide) panel.addRule(RelativeLayout.ALIGN_PARENT_END);
        if (wide) panel.setMargins(0, gap, gap, gap);
        mBinding.swipeLayout.setPadding(0, 0, 0, 0);
        mBinding.swipeLayout.setLayoutParams(panel);
        RelativeLayout.LayoutParams video = new RelativeLayout.LayoutParams(-1, wide ? -1 : ResUtil.dp2px(220));
        video.addRule(RelativeLayout.BELOW, R.id.playbackToolbar);
        if (wide) {
            video.addRule(RelativeLayout.START_OF, R.id.swipeLayout);
            video.setMargins(gap, gap, gap, gap);
        }
        mBinding.video.setLayoutParams(mFrameParams = video);
    }

    private void setRecyclerView() {
        mBinding.flag.setHasFixedSize(true);
        mBinding.flag.setItemAnimator(null);
        mBinding.flag.setLayoutManager(new FlexboxLayoutManager(this));
        mBinding.quick.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
        mBinding.quick.addItemDecoration(new SpaceItemDecoration(8));
        mBinding.flag.setAdapter(mFlagAdapter = new FlagAdapter(this));
        mBinding.quick.setAdapter(mQuickAdapter = new QuickAdapter(this, true));
        mBinding.quick.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) view.post(() -> mQuickAdapter.notifyDataSetChanged());
        });
        mBinding.episode.setHasFixedSize(true);
        mBinding.episode.setItemAnimator(null);
        mBinding.episode.addItemDecoration(new SpaceItemDecoration(4, 8));
        mBinding.episode.setLayoutManager(new GridLayoutManager(this, 4));
        mBinding.episode.setAdapter(mEpisodeAdapter = new EpisodeAdapter(this, ViewType.GRID));
        mBinding.quality.setHasFixedSize(true);
        mBinding.quality.setItemAnimator(null);
        mBinding.quality.addItemDecoration(new SpaceItemDecoration(8));
        mBinding.quality.setAdapter(mQualityAdapter = new QualityAdapter(this));
    }

    private void setVideoView() {
        mBinding.control.action.player.setVisibility(View.GONE);
        mBinding.control.action.decode.setVisibility(View.GONE);
        mBinding.control.action.danmaku.setVisibility(DanmakuSetting.isLoad() ? View.VISIBLE : View.GONE);
        mBinding.video.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> mPiP.update(this, view));
    }

    private void setVideoView(boolean isInPictureInPictureMode) {
        mBinding.swipeLayout.setVisibility(isInPictureInPictureMode ? View.GONE : View.VISIBLE);
        mBinding.playbackToolbar.setVisibility(isInPictureInPictureMode ? View.GONE : View.VISIBLE);
        if (isInPictureInPictureMode) {
            mBinding.video.setLayoutParams(new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT));
        } else {
            mBinding.video.setLayoutParams(mFrameParams);
            updatePlaybackLayout();
        }
    }

    private void setAnimator() {
        mAnimator = new ValueAnimator();
        mAnimator.setInterpolator(new DecelerateInterpolator());
        mAnimator.addUpdateListener(animation -> {
            if (isLand() || isFullscreen() || isInPictureInPictureMode()) return;
            mFrameParams.height = (int) animation.getAnimatedValue();
            mBinding.video.setLayoutParams(mFrameParams);
        });
    }

    private void setPlaybackMode() {
        PlaybackAction.setPlaybackMode(player(), mBinding.control.action.player, mBinding.control.action.decode);
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(VideoViewModel.class);
        mVod = mViewModel.createPlaybackController(this);
        observeWhenServiceReady(mViewModel.getDetail(), this::onDetailObserved);
        observeWhenServiceReady(mViewModel.getSearch(), this::onSearchObserved);
        observeWhenServiceReady(mViewModel.getPreload(), this::onPreloadObserved);
        observeWhenServiceReady(mViewModel.getPlayback(), this::onPlaybackObserved);
    }

    private void onDetailObserved(VodDetailResult result) {
        mVod.onDetailResult(result);
    }

    private void onPlaybackObserved(PlaybackResult<VodPlayRequest> result) {
        mVod.onPlaybackResult(result);
    }

    private void onPreloadObserved(PlaybackResult<VodPlayRequest> result) {
        mVod.onPreloadResult(result);
    }

    private void onSearchObserved(Result result) {
        mVod.onSearchResult(result);
    }

    @Override
    public String getVodKey() {
        return getKey();
    }

    @Override
    public String getVodId() {
        return getId();
    }

    @Override
    public void setVodId(String id) {
        getIntent().putExtra("id", id);
    }

    @Override
    public String getVodName() {
        String name = mBinding.name.getText().toString();
        return name.isEmpty() ? getName() : name;
    }

    @Override
    public String getVodPic() {
        return getPic();
    }

    @Override
    public String getVodMark() {
        return getMark();
    }

    @Override
    public boolean isSiteChangeable() {
        return getSite().isChangeable();
    }

    @Override
    public boolean isHostFinishing() {
        return isFinishing() || isDestroyed();
    }

    @Override
    public boolean isPlayerEmpty() {
        return player().isEmpty();
    }

    @Override
    public boolean hasPlaybackSession() {
        return service() != null && isOwner() && player().hasPlaySpec();
    }

    @Override
    public boolean isFullscreenForPlayback() {
        return isFullscreen();
    }

    @Override
    public boolean isLivePlayback() {
        return service() != null && isOwner() && player().isLive();
    }

    @Override
    public boolean canTrackPlaybackProgress() {
        return service() != null && isOwner() && player().isVod();
    }

    @Override
    public boolean canPreloadNext() {
        return service() != null && isOwner() && player().canPreloadNext();
    }

    @Override
    public long getPlayerPosition() {
        return player().getPosition();
    }

    @Override
    public long getPlayerDuration() {
        return player().getDuration();
    }

    @Override
    public void usePushId(String id) {
        getIntent().putExtra("key", SiteApi.PUSH).putExtra("id", id);
    }

    @Override
    public void onPlaybackRequested() {
        finishQuality(false);
        mQuality = new com.fongmi.android.tv.quality.PlaybackQualitySession(qualityNow());
        mQualitySite = getSite();
        mQualityIncognito = com.fongmi.android.tv.setting.Setting.isIncognito();
        showProgress();
    }

    @Override
    public void prepareSource(Vod item) {
        mScanReadyIdentity = "";
        mScanError = "";
        getIntent().putExtra("key", item.getSiteKey());
        getIntent().putExtra("id", item.getId());
        getIntent().putExtra("name", item.getName());
        updateSourceChoices();
        setEpisodeAdapter(List.of());
        renderFlags(List.of());
        setQualityVisible(false);
        mBinding.swipeLayout.setRefreshing(true);
        mBinding.swipeLayout.setEnabled(false);
        if (!mDetailPresented) putPic(getIntent(), item.getPic());
        mClock.setCallback(null);
        updateNavigationKey();
        player().reset();
        player().stop();
        checkControl();
    }

    @Override
    public void stopPlaybackForRefresh() {
        player().stop();
        player().clear();
        mClock.setCallback(null);
        checkControl();
    }

    @Override
    public void resetPlaybackForError(String msg) {
        finishQuality(true);
        mBinding.swipeLayout.setEnabled(true);
        PlaybackReset.afterError(player(), () -> mClock.setCallback(null));
        showError(msg);
    }

    @Override
    public void replay(long position) {
        player().replay(position);
    }

    @Override
    public void startPlayback(Result result, boolean useParse, long startPositionMs, MediaMetadata metadata) {
        startPlayer(getHistoryKey(), result, useParse, getSite().getTimeout(), startPositionMs, metadata);
    }

    @Override
    protected boolean useAutomaticRecovery() {
        return true;
    }

    @Override
    public boolean preloadPlayback(Result result, long startPositionMs, MediaMetadata metadata) {
        return player().preload(PlaySpec.from(result, getHistoryKey(), metadata), startPositionMs);
    }

    @Override
    public void clearPreload() {
        if (service() != null && isOwner()) player().clearPreload();
    }

    @Override
    public void loadDanmaku(Result result, History history, Episode episode) {
        VodPlaybackMedia.searchDanmaku(result, history, episode, player()::setDanmaku, player()::addDanmaku);
    }

    @Override
    public void renderDetail(Vod item, History history) {
        mHistory = history;
        mScanReadyIdentity = getKey() + "\u0000" + getId();
        mBinding.swipeLayout.setRefreshing(false);
        mBinding.progressLayout.showContent();
        App.removeCallbacks(mR4);
        if (!mDetailPresented) {
            mDescriptionExpanded = false;
            mBinding.content.setText("");
            mBinding.name.setText(item.getName());
            setArtwork(item.getPic());
            setText(item);
            mDetailPresented = true;
        }
        checkKeepImg();
        updateKeep();
        updateSourceChoices();
        refreshWoggDetail(getKey(), getId());
        final long generation = mScanGeneration;
        App.post(() -> {
            if (generation != mScanGeneration || isFinishing() || isDestroyed()) return;
            applyPendingScanDetail();
        });
    }

    @Override
    public void renderVodUpdate(Vod item) {
        if (!item.getId().isEmpty()) updateNavigationKey();
        if (!mDetailPresented) {
            renderVodMetadata(item.getName(), item.getPic());
            setText(item);
        }
    }

    private void renderVodMetadata(String name, String pic) {
        if (name.isEmpty() && pic.isEmpty()) return;
        if (!name.isEmpty()) mBinding.name.setText(name);
        if (!pic.isEmpty()) setArtwork();
        updateKeep();
    }

    @Override
    public void renderEmptyDetail() {
        showEmpty();
    }

    @Override
    public void renderFallbackName(String name) {
        mBinding.name.setText(name);
    }

    @Override
    public void renderFlags(List<Flag> items) {
        mBinding.flag.setVisibility(View.GONE);
        mBinding.flagTitle.setVisibility(View.GONE);
        if (!items.isEmpty()) {
            String identity = getKey() + "\u0000" + getId();
            mSourceFlags.put(identity, new ArrayList<>(items));
            long latency = mViewModel.routeLatency(getKey(), getId());
            mSourceStatus.put(identity, latency >= 0 ? latency + " ms" : "");
        }
        mFlagAdapter.addAll(items);
        renderRouteChoices();
        updateSwitchPlayback();
    }

    @Override
    public void renderEpisodes(List<Episode> items) {
        setEpisodeAdapter(items);
    }

    @Override
    public void renderFlagSelection(Flag item) {
        notifyItemChanged(mBinding.flag, mFlagAdapter);
        scrollToPosition(mBinding.flag, mFlagAdapter.getPosition());
        renderRouteChoices();
    }

    @Override
    public void renderEpisodeSelection(Episode item) {
        notifyItemChanged(mBinding.episode, mEpisodeAdapter);
        scrollToPosition(mBinding.episode, mEpisodeAdapter.getPosition());
    }

    @Override
    public void renderReverseEpisodes(List<Episode> items, boolean scroll) {
        setEpisodeAdapter(items);
        if (scroll) scrollToPosition(mBinding.episode, mEpisodeAdapter.getPosition());
    }

    @Override
    public void renderQuality(Result result, boolean visible) {
        mReactQuality = result;
        mBinding.swipeLayout.setRefreshing(false);
        mQualityAdapter.addAll(result);
        setQualityVisible(visible);
    }

    @Override
    public void renderQualityVisible(boolean visible) {
        setQualityVisible(visible);
    }

    @Override
    public void renderSources(List<Vod> items) {
        for (Vod item : items) {
            if (!PlaybackSources.title(item.getName()).equals(PlaybackSources.title(getName()))) continue;
            mSourceChoices.putIfAbsent(sourceIdentity(item), item);
        }
        updateSourceChoices();
    }

    private static String sourceIdentity(Vod item) {
        return item.getSiteKey() + "\u0000" + item.getId();
    }

    private void readSourceChoices() {
        readSourceChoices(true);
    }

    private void readSourceChoices(boolean reset) {
        stopSourceSearch();
        if (reset) {
            stopRouteLoader();
            mDetailPresented = false;
            mSourceChoices.clear();
            mSourceFlags.clear();
            mSourceStatus.clear();
            mPendingScanDetails.clear();
            mScanningSources.clear();
            mScanReadyIdentity = "";
            mScanError = "";
            observeWoggDetails();
        }
        ArrayList<Bundle> choices = getIntent().getParcelableArrayListExtra("playbackChoices");
        if (choices != null) for (Bundle choice : choices) {
            Site site = VodConfig.get().getSite(choice.getString("key", ""));
            if (site.isEmpty()) continue;
            Vod item = new Vod();
            item.setSite(site);
            item.setId(choice.getString("id", ""));
            item.setName(choice.getString("name", ""));
            mSourceChoices.putIfAbsent(sourceIdentity(item), item);
        }
        for (Vod item : PlaybackSources.load(VodConfig.getCid(), getName())) {
            mSourceChoices.putIfAbsent(sourceIdentity(item), item);
        }
        updateSourceChoices();
        if (reset || mSourceChoices.size() < 2) restoreSources();
    }

    /** Observe progressive directory snapshots without replacing the running playback session. */
    private void observeWoggDetails() {
        closeWoggDetails();
        final long generation = ++mScanGeneration;
        final int cid = VodConfig.getCid();
        mWoggDetails = com.fongmi.android.tv.api.netdisk.WoggSpider.observe((siteKey, vodId, result, complete, error) -> App.post(() -> {
            if (generation != mScanGeneration || cid != VodConfig.getCid() || isFinishing() || isDestroyed()) return;
            String identity = siteKey + "\u0000" + vodId;
            boolean current = siteKey.equals(getKey()) && vodId.equals(getId());
            if (!current && !mSourceChoices.containsKey(identity)) return;
            if (current && complete) mScanError = error == null ? "" : error;
            if (complete) mScanningSources.remove(identity);
            else mScanningSources.add(identity);
            if (result != null && !result.getList().isEmpty()) {
                Vod item = result.getVod();
                item.setSite(VodConfig.get().getSite(siteKey));
                if (current) {
                    mPendingScanDetails.put(identity, item);
                    applyPendingScanDetail();
                } else if (!item.getFlags().isEmpty()) {
                    mSourceFlags.put(identity, new ArrayList<>(item.getFlags()));
                }
            }
            mSourceStatus.put(identity, !complete ? "扫描中" : error == null || error.isEmpty() ? "" : error);
            renderRouteChoices();
            publishScanDetail();
        }));
    }

    private void applyPendingScanDetail() {
        String identity = getKey() + "\u0000" + getId();
        if (!identity.equals(mScanReadyIdentity) || !mDetailPresented || mHistory == null || mVod == null) return;
        Vod pending = mPendingScanDetails.remove(identity);
        if (pending != null && !pending.getFlags().isEmpty()) mVod.mergeDetailUpdate(pending);
    }

    private void refreshWoggDetail(String siteKey, String vodId) {
        if (siteKey.equals(getKey()) && vodId.equals(getId())) mScanError = "";
        com.fongmi.android.tv.api.netdisk.WoggSpider.refresh(siteKey, vodId);
        if (com.fongmi.android.tv.api.netdisk.WoggSpider.isScanning(siteKey, vodId)) mScanningSources.add(siteKey + "\u0000" + vodId);
    }

    private void publishScanDetail() {
        if (mDetailControls != null) mDetailControls.publish();
        if (mWebControls != null) mWebControls.publish();
    }

    private void closeWoggDetails() {
        ++mScanGeneration;
        if (mWoggDetails == null) return;
        try { mWoggDetails.close(); }
        catch (Exception error) { android.util.Log.w("WoggScan", "Cannot close detail observer", error); }
        mWoggDetails = null;
    }

    private void restoreSources() {
        String title = PlaybackSources.title(getName());
        if (title.isEmpty() || SiteApi.PUSH.equals(getKey())) return;
        int cid = VodConfig.getCid();
        mSourceSearch = new AllSourcesSearch(getName(), new SearchSession.Listener<>() {
            @Override
            public void onResult(Site site, Result result) {
                if (cid == VodConfig.getCid() && title.equals(PlaybackSources.title(getName()))) renderSources(result.getList());
            }

            @Override
            public void onProgress(int finished, int total, int failed, boolean discovering) {
                if (!discovering && finished == total) {
                    stopSourceSearch();
                    if (total > 0 && failed == total && cid == VodConfig.getCid() && title.equals(PlaybackSources.title(getName()))) Notify.show(R.string.phone_playback_sources_unavailable);
                }
            }
        });
    }

    private void stopSourceSearch() {
        if (mSourceSearch != null) mSourceSearch.close();
        mSourceSearch = null;
    }

    private void updateSourceChoices() {
        Vod current = new Vod();
        current.setSite(getSite().isEmpty() ? Site.get(getKey(), "") : getSite());
        current.setId(getId());
        current.setName(getName());
        mSourceChoices.putIfAbsent(sourceIdentity(current), current);
        List<Vod> choices = new ArrayList<>(mSourceChoices.values());
        PlaybackSources.save(VodConfig.getCid(), getName(), choices);
        renderRouteChoices();
        loadSourceRoutes();
        int visibility = choices.isEmpty() ? View.GONE : View.VISIBLE;
        mBinding.quick.setVisibility(visibility);
        mBinding.sourceHeader.setVisibility(visibility);
        updateSwitchPlayback();
    }

    private void renderRouteChoices() {
        if (mQuickAdapter == null) return;
        List<QuickAdapter.Route> routes = new ArrayList<>();
        for (Vod source : mSourceChoices.values()) {
            String identity = sourceIdentity(source);
            List<Flag> flags = mSourceFlags.get(identity);
            String status = mSourceStatus.getOrDefault(identity, "加载中");
            if (flags == null || flags.isEmpty()) routes.add(new QuickAdapter.Route(source, null, status, 1));
            else for (int i = 0; i < flags.size(); i++) routes.add(new QuickAdapter.Route(source, flags.get(i), status.equals("加载中") ? "" : status, i + 1));
        }
        routes.sort(java.util.Comparator.comparing(route -> !QuickAdapter.isNetdisk(route)));
        mWebRoutes = List.copyOf(routes);
        String flag = mFlagAdapter.getItemCount() == 0 ? "" : mFlagAdapter.get(mFlagAdapter.getPosition()).getFlag();
        mQuickAdapter.setItems(routes, getKey(), getId(), flag);
        if (mSourceDialogAdapter != null) mSourceDialogAdapter.setItems(routes, getKey(), getId(), flag);
    }

    private void showSourceDialog() {
        if (mSourceDialog != null && mSourceDialog.isShowing()) return;
        androidx.recyclerview.widget.RecyclerView list = new androidx.recyclerview.widget.RecyclerView(this);
        list.setLayoutManager(new GridLayoutManager(this, 2));
        list.addItemDecoration(new SpaceItemDecoration(2, 8));
        list.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(8), ResUtil.dp2px(12), ResUtil.dp2px(8));
        list.setClipToPadding(false);
        mSourceDialogAdapter = new QuickAdapter(route -> {
            onRouteClick(route);
            if (route.flag() != null && mSourceDialog != null) mSourceDialog.dismiss();
        });
        list.setAdapter(mSourceDialogAdapter);
        renderRouteChoices();
        int height = Math.min(ResUtil.getScreenHeight() / 2,
                ResUtil.dp2px(Math.max(1, (mSourceDialogAdapter.getItemCount() + 1) / 2) * 44 + 16));
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.addView(list, new android.widget.FrameLayout.LayoutParams(-1, height));
        mSourceDialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.phone_choose_source).setView(container)
                .setNegativeButton(android.R.string.cancel, null).create();
        mSourceDialog.setOnDismissListener(dialog -> {
            mSourceDialogAdapter = null;
            mSourceDialog = null;
        });
        mSourceDialog.show();
        if (mSourceDialog.getWindow() != null) {
            int width = Math.min((int) (getResources().getDisplayMetrics().widthPixels * 0.94f), ResUtil.dp2px(640));
            mSourceDialog.getWindow().setLayout(width, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void loadSourceRoutes() {
        if (mRouteLoader != null || isFinishing() || isDestroyed()) return;
        List<Vod> pending = new ArrayList<>();
        for (Vod item : mSourceChoices.values()) {
            if (item.getSiteKey().equals(getKey()) && item.getId().equals(getId())) continue;
            if (!mSourceStatus.containsKey(sourceIdentity(item))) pending.add(item);
        }
        if (pending.isEmpty()) return;
        for (Vod item : pending) mSourceStatus.put(sourceIdentity(item), "加载中");
        mRouteLoader = new SearchCoordinator<>(3, App::post);
        mRouteLoader.start(pending, 15000, source -> () -> {
            try {
                List<Flag> flags = mViewModel.routeDetail(source.getSiteKey(), source.getId()).getVod().getFlags();
                long latency = mViewModel.routeLatency(source.getSiteKey(), source.getId());
                return new RouteDetail(flags, flags.isEmpty() ? "无线路" : latency >= 0 ? latency + " ms" : "");
            } catch (Exception e) {
                return new RouteDetail(List.of(), "失败");
            }
        }, new SearchCoordinator.Listener<>() {
            @Override public void onResult(Vod source, RouteDetail result) {
                String identity = sourceIdentity(source);
                // Active playback owns its mutable flags; discovery must never replace them.
                if (!result.flags().isEmpty() && !(source.getSiteKey().equals(getKey()) && source.getId().equals(getId()) && mFlagAdapter.getItemCount() > 0))
                    mSourceFlags.put(identity, result.flags());
                mSourceStatus.put(identity, result.status());
                refreshWoggDetail(source.getSiteKey(), source.getId());
                renderRouteChoices();
            }
            @Override public void onProgress(int finished, int total, int failed) {
                if (finished != total) return;
                for (Vod source : pending) {
                    String identity = sourceIdentity(source);
                    if ("加载中".equals(mSourceStatus.get(identity))) mSourceStatus.put(identity, "超时");
                }
                stopRouteLoader();
                renderRouteChoices();
                loadSourceRoutes();
            }
        });
    }

    private void stopRouteLoader() {
        if (mRouteLoader != null) mRouteLoader.close();
        mRouteLoader = null;
    }

    @Override public void onRouteClick(QuickAdapter.Route route) {
        if (route.flag() == null) {
            mSourceStatus.remove(sourceIdentity(route.source()));
            loadSourceRoutes();
            renderRouteChoices();
        } else if (route.source().getSiteKey().equals(getKey()) && route.source().getId().equals(getId())) {
            mVod.selectFlag(route.flag());
        } else mVod.selectSource(route.source(), route.flag());
    }

    private void updateSwitchPlayback() {
        mBinding.switchPlay.setVisibility(mSourceChoices.size() > 1 || mFlagAdapter.getItemCount() > 1 ? View.VISIBLE : View.GONE);
    }

    private void switchPlayback() {
        int nextFlag = mFlagAdapter.getPosition() + 1;
        if (nextFlag < mFlagAdapter.getItemCount()) {
            mVod.selectFlag(mFlagAdapter.get(nextFlag));
            return;
        }
        List<Vod> choices = new ArrayList<>(mSourceChoices.values());
        for (int i = 0; i < choices.size(); i++) {
            Vod item = choices.get(i);
            if (!item.getSiteKey().equals(getKey()) || !item.getId().equals(getId())) continue;
            if (choices.size() > 1) onItemClick(choices.get((i + 1) % choices.size()));
            else if (mFlagAdapter.getItemCount() > 1) mVod.selectFlag(mFlagAdapter.get(0));
            break;
        }
    }

    @Override
    public void renderHistory(History history) {
        String requestedSource = getIntent().getStringExtra("reactSourceId");
        if (requestedSource != null && !requestedSource.isEmpty()) {
            getIntent().removeExtra("reactSourceId");
            for (int i = 0; i < mFlagAdapter.getItemCount(); i++) {
                Flag candidate = mFlagAdapter.get(i);
                if (requestedSource.equals(candidate.getFlag()) || requestedSource.equals("line:" + i)) {
                    history.setVodFlag(candidate.getFlag());
                    break;
                }
            }
        }
        mHistory = history;
        mBinding.control.action.opening.setText(history.getOpening() <= 0 ? getString(R.string.play_op) : Util.timeMs(history.getOpening()));
        mBinding.control.action.ending.setText(history.getEnding() <= 0 ? getString(R.string.play_ed) : Util.timeMs(history.getEnding()));
        player().setSpeed(SpeedSetting.getPlayback());
        setScale(getScale());
    }

    @Override
    public void renderUseParse(boolean useParse) {
        setUseParse(useParse);
        mBinding.control.action.parse.setVisibility(isUseParse() && !isFullscreen() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void renderArtwork(String url) {
        if (!mDetailPresented) setArtwork(url);
    }

    @Override
    public void renderDescription(String desc) {
        if (!mDetailPresented) setText(mBinding.content, 0, desc);
    }

    @Override
    public void renderPlaybackMetadata(MediaMetadata metadata) {
        if (service() != null && isOwner()) player().setMetadata(metadata);
        mBinding.control.title.setText(metadata.displayTitle);
        mBinding.control.title.setSelected(true);
    }

    @Override
    public void onDetailFallbackScheduled() {
        App.post(mR4, 10000);
    }

    @Override
    public void onDetailFallbackCancelled() {
        App.removeCallbacks(mR4);
    }

    @Override
    public void onSearchStarted(String keyword) {
        updateSourceChoices();
    }

    @Override
    public void onSearchResult() {
        App.removeCallbacks(mR4);
    }

    @Override
    public void showDetailMessage(String msg) {
        if (!TextUtils.isEmpty(msg)) Notify.show(R.string.phone_playback_try_line);
    }

    @Override
    public void showSwitchLine(Flag flag) {
        Notify.show(R.string.phone_playback_switching);
    }

    @Override
    public void showSwitchSource(Vod item) {
        Notify.show(R.string.phone_playback_switching);
    }

    @Override
    public void showEpisodeReady(Episode item) {
        Notify.show(getString(R.string.play_ready, item.getName()));
    }

    @Override
    public void showNoNext(boolean reversed) {
        Notify.show(reversed ? R.string.error_play_prev : R.string.error_play_next);
    }

    @Override
    public void showNoPrev(boolean reversed) {
        Notify.show(reversed ? R.string.error_play_next : R.string.error_play_prev);
    }

    @Override
    public void finishVod() {
        finish();
    }

    private void checkId() {
        mVod.checkId();
    }

    private void checkLand() {
        if (isPort() && ResUtil.isLand(this)) enterFullscreen();
    }

    private void showEmpty() {
        showError(getString(R.string.error_detail));
        mBinding.swipeLayout.setEnabled(true);
        mBinding.progressLayout.showContent();
    }

    private void setText(Vod item) {
        mBinding.site.setVisibility(View.GONE);
        mBinding.director.setVisibility(View.GONE);
        mBinding.actor.setVisibility(View.GONE);
        setText(mBinding.content, 0, item.getContent());
        setText(mBinding.remark, 0, item.getRemarks());
        setOther(mBinding.other, item);
    }

    private void setText(TextView view, int resId, String text) {
        if (TextUtils.isEmpty(text) && !TextUtils.isEmpty(view.getText())) return;
        view.setText(Sniffer.buildClickable(resId > 0 ? getString(resId, text) : text, this::clickableSpan), TextView.BufferType.SPANNABLE);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        if (view == mBinding.content) setContentVisible();
        view.setLinkTextColor(getColor(R.color.night_accent));
        CustomMovement.bind(view);
    }

    private void setContentVisible() {
        boolean hasContent = !TextUtils.isEmpty(mBinding.content.getText());
        mBinding.contentLayout.setVisibility(hasContent ? View.VISIBLE : View.GONE);
        mBinding.content.setVisibility(hasContent && mDescriptionExpanded ? View.VISIBLE : View.GONE);
        mBinding.contentToggle.setText(mDescriptionExpanded ? R.string.phone_playback_collapse_description : R.string.phone_playback_expand_description);
        ViewCompat.setStateDescription(mBinding.contentToggle, getString(mDescriptionExpanded ? R.string.phone_playback_expanded : R.string.phone_playback_collapsed));
    }

    private ClickableSpan clickableSpan(Result result) {
        return new ClickableSpan() {
            @Override
            public void onClick(@NonNull View view) {
                FolderActivity.start(getActivity(), getKey(), result);
                ((TextView) view).setMaxLines(Integer.MAX_VALUE);
                setRedirect(true);
            }
        };
    }

    private void setOther(TextView view, Vod item) {
        StringBuilder sb = new StringBuilder();
        for (String value : new String[]{item.getYear(), item.getArea(), item.getTypeName()}) {
            if (value.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(value);
        }
        view.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
        view.setText(sb.toString());
    }

    @Override
    public void onItemClick(Flag item) {
        mVod.selectFlag(item);
    }

    @Override
    public void onItemClick(Episode item) {
        if (shouldEnterFullscreen(item)) return;
        mVod.selectEpisode(item);
    }

    @Override
    public void onItemClick(Result result) {
        mVod.selectQuality(result);
    }

    public void onItemClick(Vod item) {
        if (item.getSiteKey().equals(getKey()) && item.getId().equals(getId())) return;
        mVod.selectSource(item);
    }

    private void setEpisodeAdapter(List<Episode> items) {
        mBinding.episodeCount.setText(getString(R.string.phone_playback_episode_count, items.size()));
        ViewGroup.LayoutParams params = mBinding.episode.getLayoutParams();
        params.height = ResUtil.dp2px(Math.max(0, Math.min(5, (items.size() + 3) / 4) * 44 - 8));
        mBinding.episode.setLayoutParams(params);
        mBinding.control.action.episodes.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.control.next.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.control.prev.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.reverse.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.episode.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.more.setVisibility(items.size() < 10 ? View.GONE : View.VISIBLE);
        mEpisodeAdapter.addAll(items);
        String requestedEpisode = getIntent().getStringExtra("reactEpisodeId");
        if (requestedEpisode != null && !items.isEmpty()) {
            for (int i = 0; i < items.size(); i++) {
                Episode selected = items.get(i);
                if (requestedEpisode.equals(selected.getUrl()) || requestedEpisode.equals(selected.getName()) || requestedEpisode.equals("episode:" + i)) {
                    getIntent().removeExtra("reactEpisodeId");
                    mBinding.video.post(() -> mVod.selectEpisode(selected));
                    break;
                }
            }
        }
    }

    private void setQualityVisible(boolean visible) {
        mBinding.qualityText.setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.quality.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void onName() {
        String name = mBinding.name.getText().toString();
        Notify.show(getString(R.string.detail_search, name));
        mVod.search(name);
    }

    private void onMore() {
        EpisodeGridDialog.create().reverse(mHistory.isRevSort()).episodes(mEpisodeAdapter.getItems()).show(this);
    }

    private void onActor() {
        mBinding.actor.setMaxLines(mBinding.actor.getMaxLines() == 1 ? Integer.MAX_VALUE : 1);
    }

    private void onDirector() {
        mBinding.director.setMaxLines(mBinding.director.getMaxLines() == 1 ? Integer.MAX_VALUE : 1);
    }

    private void onContent() {
        mDescriptionExpanded = !mDescriptionExpanded;
        setContentVisible();
    }

    private void onReverse() {
        mVod.setRevSort(!mHistory.isRevSort());
        mVod.reverseEpisode(false);
    }

    private boolean onChange() {
        mVod.manualSwitchSource();
        return true;
    }

    private boolean onCopy() {
        Util.copy(mBinding.content.getText().toString());
        return true;
    }

    private void onBack() {
        if (isFullscreen()) exitFullscreen();
        else finish();
    }

    private void onCast() {
        CastDialog.create(player()).history(mHistory).show(this);
    }

    private void onInfo() {
        InfoDialog.create(player()).show(this);
    }

    private void onKeep() {
        Keep keep = Keep.find(getHistoryKey());
        Notify.show(keep != null ? R.string.keep_del : R.string.keep_add);
        if (keep != null) keep.delete();
        else createKeep();
        checkKeepImg();
    }

    private void checkPlay() {
        setR1Callback();
        if (player().isPlaying()) onPaused();
        else if (player().isEmpty()) onRefresh();
        else onPlay();
    }

    private void checkNext() {
        checkNext(true);
    }

    private void checkNext(boolean notify) {
        setR1Callback();
        mVod.nextEpisode(notify);
    }

    private void checkPrev() {
        setR1Callback();
        mVod.prevEpisode(true);
    }

    private void onSetting() {
        ControlDialog.create().parent(mBinding).parse(isUseParse()).player(player()).show(this);
    }

    private void onLock() {
        setLock(!isLock());
        setRequestedOrientation(getLockOrient());
        mKeyDown.setLock(isLock());
        checkLockImg();
        showControl();
    }

    private void onRotate() {
        setR1Callback();
        setRotate(!isRotate());
        setRequestedOrientation(PlaybackOrientation.getRotateOrientation(this));
    }

    private void onTrack(View view) {
        TrackDialog.create().type(Integer.parseInt(view.getTag().toString())).player(player()).view(mBinding.player.getSubtitleView()).show(this);
        hideControl();
    }

    private void onEdition() {
        EditionDialog.create().player(player()).show(this);
        hideControl();
    }

    private void onChapter() {
        ChapterDialog.create().player(player()).show(this);
        hideControl();
    }

    private void onDanmaku() {
        DanmakuDialog.create().player(player()).show(this);
        hideControl();
    }

    private void onDanmakuShow() {
        DanmakuSetting.putShow(!DanmakuSetting.isShow());
        checkDanmakuImg();
        syncDanmakuEnabled();
    }

    private void onRepeat() {
        player().setRepeatOne(!player().isRepeatOne());
        mBinding.control.action.repeat.setSelected(player().isRepeatOne());
    }

    @Override
    public void onRepeatModeChanged(int repeatMode) {
        mBinding.control.action.repeat.setSelected(player().isRepeatOne());
    }

    private void onScale() {
        int index = getScale();
        String[] array = ResUtil.getStringArray(R.array.select_scale);
        if (mKeyDown.getScale() != 1.0f) mKeyDown.resetScale();
        else setScale(index == array.length - 1 ? 0 : ++index);
        setR1Callback();
    }

    private void onSpeed() {
        SpeedSettingDialog.create().player(player()).save(true).show(this);
        hideControl();
    }

    private boolean onSpeedLong() {
        SpeedSetting.putPlayback(PlaybackAction.toggleSpeed(player(), mBinding.widget.message));
        setR1Callback();
        return true;
    }

    private void onReset() {
        onRefresh();
    }

    private void onParse() {
        ParseDialog.create().show(this);
        hideControl();
    }

    private void onReplay() {
        mVod.replay();
    }

    private void onRefresh() {
        mVod.refresh();
    }

    private void onEnding() {
        long position = player().getPosition();
        long duration = player().getDuration();
        if (player().canSetEnding(position, duration)) setEnding(duration - position);
        setR1Callback();
    }

    private boolean onEndingReset() {
        setR1Callback();
        setEnding(0);
        return true;
    }

    private void setEnding(long ending) {
        mVod.setEnding(ending);
        mBinding.control.action.ending.setText(ending <= 0 ? getString(R.string.play_ed) : Util.timeMs(mHistory.getEnding()));
    }

    private void onOpening() {
        long position = player().getPosition();
        long duration = player().getDuration();
        if (player().canSetOpening(position, duration)) setOpening(position);
        setR1Callback();
    }

    private boolean onOpeningReset() {
        setR1Callback();
        setOpening(0);
        return true;
    }

    private void setOpening(long opening) {
        mVod.setOpening(opening);
        mBinding.control.action.opening.setText(opening <= 0 ? getString(R.string.play_op) : Util.timeMs(mHistory.getOpening()));
    }

    private void onEpisodes() {
        EpisodeListDialog.create().episodes(mEpisodeAdapter.getItems()).show(this);
    }

    private boolean onActionTouch(View v, MotionEvent e) {
        setR1Callback();
        return false;
    }

    private void onSwipeRefresh() {
        mViewModel.invalidateRouteDetail(getKey(), getId());
        mVod.requestDetail();
    }

    private boolean shouldEnterFullscreen(Episode item) {
        boolean enter = !isFullscreen() && item.isSelected();
        if (enter) enterFullscreen();
        return enter;
    }

    private void enterFullscreen() {
        if (isFullscreen()) return;
        setFullscreen(true);
        if (embeddedReactDetail()) {
            mBinding.video.setClipBounds(null);
            mBinding.video.setVisibility(View.VISIBLE);
            if (mDetailHolder != null) mDetailHolder.setVisibility(View.INVISIBLE);
        }
        if (isLand() && !player().isPortrait()) setTransition();
        mBinding.video.setLayoutParams(new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT));
        mWebPreviousOrientation = getRequestedOrientation();
        setRequestedOrientation(webControlsActive() ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : PlaybackOrientation.getEnterFullscreenOrientation(player().isPortrait()));
        mBinding.control.title.setVisibility(View.INVISIBLE);
        setRotate(player().isPortrait());
        mKeyDown.resetScale();
        App.post(mR3, 2000);
        showControl();
    }

    private void exitFullscreen() {
        if (getIntent().getBooleanExtra("reactPlayback", false) && !embeddedReactDetail()) { finish(); return; }
        if (!isFullscreen()) return;
        if (embeddedReactDetail()) {
            setFullscreen(false);
            setRequestedOrientation(mWebPreviousOrientation);
            if (mDetailHolder != null) mDetailHolder.setVisibility(View.VISIBLE);
            mBinding.video.setVisibility(View.INVISIBLE);
            if (mDetailControls != null) mDetailControls.publish();
            return;
        }
        setFullscreen(false);
        if (isLand() && !player().isPortrait()) setTransition();
        setRequestedOrientation(webControlsActive() ? mWebPreviousOrientation : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        mBinding.episode.postDelayed(() -> mBinding.episode.scrollToPosition(mEpisodeAdapter.getPosition()), 100);
        mBinding.control.title.setVisibility(View.INVISIBLE);
        mBinding.video.setLayoutParams(mFrameParams);
        updatePlaybackLayout();
        mKeyDown.resetScale();
        App.post(mR3, 2000);
        setRotate(false);
        hideControl();
    }

    private void setTransition() {
        ChangeBounds transition = new ChangeBounds();
        transition.setDuration(150);
        ViewGroup parent = (ViewGroup) mBinding.video.getParent();
        TransitionManager.beginDelayedTransition(parent, transition);
    }

    private int getLockOrient() {
        return PlaybackOrientation.getLockOrientation(this, isLock(), isRotate(), isPort() && isAutoRotate());
    }

    private void showProgress() {
        if (!mWebBuffering) {
            Traffic.reset();
            mWebNetworkSpeed = "";
        }
        mWebBuffering = true;
        mBinding.progress.getRoot().setVisibility(webControlsActive() ? View.GONE : View.VISIBLE);
        App.removeCallbacks(mR2);
        App.post(mR2, 0);
        hideError();
    }

    private void hideProgress() {
        mWebBuffering = false;
        mWebNetworkSpeed = "";
        mBinding.progress.getRoot().setVisibility(View.GONE);
        App.removeCallbacks(mR2);
        Traffic.reset();
    }

    private void showError(String text) {
        mWebError = getString(R.string.phone_playback_try_line);
        PlaybackAction.hideSpeedHint(mBinding.widget.message);
        mBinding.widget.error.setVisibility(webControlsActive() ? View.GONE : View.VISIBLE);
        mBinding.widget.error.setText(R.string.phone_playback_try_line);
        hideProgress();
    }

    private void hideError() {
        mWebError = "";
        mBinding.widget.error.setVisibility(View.GONE);
        mBinding.widget.error.setText("");
    }

    private void syncDanmakuEnabled() {
        player().setDanmakuEnabled(DanmakuSetting.isShow());
    }

    private void hideDanmaku() {
        player().setDanmakuEnabled(false);
    }

    private void showControl() {
        if (service() == null || isInPictureInPictureMode()) return;
        if (webControlsActive()) {
            mBinding.control.getRoot().setVisibility(View.GONE);
            mWebControls.setVisible(true);
            mWebControls.showControls();
            mWebControls.publish();
            return;
        }
        mBinding.control.danmaku.setVisibility(isLock() || !player().haveDanmaku() ? View.GONE : View.VISIBLE);
        mBinding.control.setting.setVisibility(mHistory == null ? View.GONE : View.VISIBLE);
        mBinding.control.right.rotate.setVisibility(isFullscreen() && !isLock() ? View.VISIBLE : View.GONE);
        mBinding.control.keep.setVisibility(mHistory == null || isFullscreen() ? View.GONE : View.VISIBLE);
        mBinding.control.action.getRoot().setVisibility(View.GONE);
        mBinding.control.right.lock.setVisibility(isFullscreen() ? View.VISIBLE : View.GONE);
        mBinding.control.action.parse.setVisibility(isUseParse() && !isFullscreen() ? View.VISIBLE : View.GONE);
        mBinding.control.info.setVisibility(player().isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.control.cast.setVisibility(player().isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.control.center.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.bottom.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.back.setVisibility(isFullscreen() && !isLock() ? View.VISIBLE : View.GONE);
        mBinding.control.top.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.getRoot().bringToFront();
        mBinding.control.getRoot().setVisibility(View.VISIBLE);
        setR1Callback();
    }

    private void hideControl() {
        mBinding.control.getRoot().setVisibility(View.GONE);
        if (webControlsActive()) mWebControls.hideControls();
        App.removeCallbacks(mR1);
    }

    private void dismissDialogs() {
        for (Fragment fragment : getSupportFragmentManager().getFragments()) if (fragment instanceof DialogFragment dialog) dialog.dismiss();
    }

    private void setTraffic() {
        if (!mWebBuffering) return;
        mWebNetworkSpeed = Traffic.getSpeed();
        mBinding.progress.traffic.setText(mWebNetworkSpeed);
        mBinding.progress.traffic.setVisibility(mWebNetworkSpeed.isEmpty() ? View.GONE : View.VISIBLE);
        if (webControlsActive()) mWebControls.publish();
        App.post(mR2, 1000);
    }

    private void setOrient() {
        if (!isFullscreen() && !isLock()) setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private void setR1Callback() {
        App.removeCallbacks(mR1);
        if (isScrubbing() || !player().isPlaying()) return;
        App.post(mR1, Constant.INTERVAL_HIDE);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Keep controls stable for the entire press, including buttons and time-bar scrubbing.
        if (mBinding != null && isVisible(mBinding.control.getRoot())) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) App.removeCallbacks(mR1);
            else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) setR1Callback();
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onScrubbingChanged(boolean scrubbing) {
        if (scrubbing && mQuality != null) mQuality.seek(qualityNow());
        if (scrubbing) App.removeCallbacks(mR1);
        else if (isVisible(mBinding.control.getRoot())) setR1Callback();
    }

    private void setArtwork(String url) {
        mHistory.setVodPic(url);
        setArtwork();
    }

    private void setArtwork() {
        ImgUtil.load(this, mHistory.getVodPic(), new CustomTarget<>() {
            @Override
            public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
                mBinding.player.setDefaultArtwork(resource);
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                mBinding.player.setDefaultArtwork(errorDrawable);
            }
        });
    }

    private void saveHistory(boolean exit) {
        PlaybackService service = service();
        boolean owner = service != null && getPlaybackKey().equals(service.player().getKey());
        long position = owner ? service.player().getPosition() : C.TIME_UNSET;
        long duration = owner ? service.player().getDuration() : C.TIME_UNSET;
        if (mVod != null) mVod.saveHistory(exit, System.currentTimeMillis(), position, duration);
    }

    private void checkControl() {
        if (isVisible(mBinding.control.getRoot())) showControl();
    }

    private void checkKeepImg() {
        mBinding.control.keep.setImageResource(Keep.find(getHistoryKey()) == null ? R.drawable.ic_control_keep_off : R.drawable.ic_control_keep_on);
    }

    private void checkLockImg() {
        mBinding.control.right.lock.setImageResource(isLock() ? R.drawable.ic_control_lock_on : R.drawable.ic_control_lock_off);
    }

    private void checkDanmakuImg() {
        mBinding.control.danmaku.setImageResource(DanmakuSetting.isShow() ? R.drawable.ic_control_danmaku_on : R.drawable.ic_control_danmaku_off);
    }

    private void createKeep() {
        Keep keep = new Keep();
        keep.setKey(getHistoryKey());
        keep.setCid(VodConfig.getCid());
        keep.setVodPic(mHistory.getVodPic());
        keep.setVodName(mHistory.getVodName());
        keep.setSiteName(getSite().getName());
        keep.setCreateTime(System.currentTimeMillis());
        keep.save();
    }

    private void updateKeep() {
        Keep keep = Keep.find(getHistoryKey());
        if (keep != null) {
            keep.setVodName(mHistory.getVodName());
            keep.setVodPic(mHistory.getVodPic());
            keep.save();
        }
    }

    private final PlaybackService.NavigationCallback mNavigationCallback = new PlaybackService.NavigationCallback() {
        @Override
        public void onNext() {
            checkNext();
        }

        @Override
        public void onPrev() {
            checkPrev();
        }

        @Override
        public void onStop() {
            finish();
        }

        @Override
        public void onReplay() {
            VideoActivity.this.onReplay();
        }

        @Override
        public void onAudio() {
            Util.moveToBackground(VideoActivity.this);
            setAudioOnly(true);
        }
    };

    @Override
    protected String getPlaybackKey() {
        return getHistoryKey();
    }

    @Override
    protected void onPrepare() {
        setPlaybackMode();
        checkControl();
    }

    @Override
    protected void onDecodeChanged() {
        setPlaybackMode();
    }

    @Override
    public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPosition, @NonNull Player.PositionInfo newPosition, int reason) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK && mQuality != null) mQuality.seek(qualityNow());
    }

    @Override
    protected void onTracksChanged() {
        setTrackVisible();
    }

    @Override
    protected void onMediaOptionsChanged() {
        setMediaOptionVisible();
    }

    @Override
    protected void onError(String msg) {
        finishQuality(true);
        mVod.playbackError(msg);
    }

    @Override
    protected void onReclaim() {
        mVod.refresh();
    }

    @Override
    protected void onStateChanged(int state) {
        switch (state) {
            case Player.STATE_BUFFERING:
                if (mQuality != null) mQuality.buffering(true, qualityNow());
                showProgress();
                mClock.setCallback(null);
                break;
            case Player.STATE_READY:
                if (mQuality != null) mQuality.buffering(false, qualityNow());
                hideProgress();
                checkControl();
                player().reset();
                mClock.setCallback(this);
                break;
            case Player.STATE_ENDED:
                finishQuality(false);
                hideProgress();
                setR1Callback();
                mVod.playbackEnded();
                updatePlayControl(false);
                mClock.setCallback(null);
                break;
        }
    }

    @Override
    protected void onPlayingChanged(boolean isPlaying) {
        if (mQuality != null) mQuality.playing(isPlaying, qualityNow());
        if (isPlaying || isPaused()) updatePlayControl(isPlaying);
    }

    private void updatePlayControl(boolean isPlaying) {
        mBinding.control.play.setImageResource(isPlaying ? androidx.media3.ui.R.drawable.exo_icon_pause : androidx.media3.ui.R.drawable.exo_icon_play);
        mPiP.update(this, isPlaying);
    }

    @Override
    protected void onSizeChanged(VideoSize size) {
        changeHeight();
        checkOrientation();
    }

    @Override
    public void onTimeChanged(long time) {
        if (!isOwner() || !player().isVod()) return;
        long position = player().getPosition();
        long duration = player().getDuration();
        if (position < 0 || duration <= 0) return;
        mVod.onTimeChanged(time, position, duration);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCastEvent(CastEvent event) {
        if (isRedirect()) return;
        ReceiveDialog.create().event(event).show(this);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        if (isRedirect()) return;
        if (event.getType() == RefreshEvent.Type.DETAIL) mVod.requestDetail();
        else if (event.getType() == RefreshEvent.Type.PLAYER) mVod.refresh();
        else if (event.getType() == RefreshEvent.Type.VOD) mVod.updateVod(event.getVod());
        else if (event.getType() == RefreshEvent.Type.SUBTITLE) player().setSub(Sub.from(event.getPath()));
        else if (event.getType() == RefreshEvent.Type.DANMAKU) player().setDanmaku(Danmaku.from(event.getPath()));
    }

    @Override
    protected long startPositionMs() {
        return mVod == null ? C.TIME_UNSET : mVod.startPositionMs();
    }

    private void checkOrientation() {
        if (webControlsActive()) return;
        if (isFullscreen() && !isRotate() && player().isPortrait()) {
            setRequestedOrientation(PlaybackOrientation.getPortraitVideoSizeOrientation());
            setRotate(true);
        } else if (isFullscreen() && isRotate() && player().isLandscape()) {
            setRequestedOrientation(PlaybackOrientation.getLandscapeVideoSizeOrientation());
            setRotate(false);
        }
    }

    private void changeHeight() {
        if (isLand() || isFullscreen() || isInPictureInPictureMode()) return;
        int fixedHeight = ResUtil.dp2px(220);
        if (mBinding.video.getHeight() == fixedHeight) return;
        if (mAnimator.isRunning()) mAnimator.cancel();
        mFrameParams.height = fixedHeight;
        mBinding.video.setLayoutParams(mFrameParams);
    }

    private void setTrackVisible() {
        PlaybackAction.setTracks(player(), mBinding.control.action.text, mBinding.control.action.audio, mBinding.control.action.video);
    }

    private void setMediaOptionVisible() {
        PlaybackAction.setMediaOptions(player(), mBinding.control.action.edition, mBinding.control.action.chapter);
    }

    private void onPaused() {
        if (mQuality != null) mQuality.pause(qualityNow());
        controller().pause();
        showControl();
        App.removeCallbacks(mR1);
    }

    private void onPlay() {
        if (mQuality != null) mQuality.resume(qualityNow());
        if (mHistory != null && isEnded()) controller().seekTo(mHistory.getOpening());
        if (!player().isEmpty() && isIdle()) controller().prepare();
        controller().play();
    }

    private boolean isFullscreen() {
        return fullscreen;
    }

    private void setFullscreen(boolean fullscreen) {
        Util.toggleFullscreen(this, this.fullscreen = fullscreen);
        if (fullscreen) mBinding.getRoot().setPadding(0, 0, 0, 0);
        ViewCompat.requestApplyInsets(mBinding.getRoot());
        mBinding.control.fullscreen.setImageResource(fullscreen ? androidx.media3.ui.R.drawable.exo_icon_fullscreen_exit : androidx.media3.ui.R.drawable.exo_icon_fullscreen_enter);
        mBinding.control.fullscreen.setContentDescription(getString(fullscreen ? R.string.phone_fullscreen_exit : R.string.phone_fullscreen_enter));
        if (embeddedReactDetail()) {
            mBinding.swipeLayout.setVisibility(View.GONE);
            mBinding.statusBar.setVisibility(View.GONE);
            mBinding.playbackToolbar.setVisibility(View.GONE);
            return;
        }
        mBinding.swipeLayout.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
        mBinding.statusBar.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
        mBinding.playbackToolbar.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
    }

    public boolean isUseParse() {
        return useParse;
    }

    public void setUseParse(boolean useParse) {
        this.useParse = useParse;
    }

    public boolean isRotate() {
        return rotate;
    }

    public void setRotate(boolean rotate) {
        this.rotate = rotate;
        if (fullscreen && !rotate) setPadding(mBinding.control.getRoot());
        else noPadding(mBinding.control.getRoot());
    }

    private void notifyItemChanged(RecyclerView view, RecyclerView.Adapter<?> adapter) {
        view.post(() -> adapter.notifyItemRangeChanged(0, adapter.getItemCount()));
    }

    private void scrollToPosition(RecyclerView view, int position) {
        view.post(() -> view.scrollToPosition(position));
    }

    @Override
    public void onCasted() {
        player().stop();
    }

    @Override
    public void onScale(int tag) {
        mKeyDown.resetScale();
        setScale(tag);
    }

    @Override
    public void onParse(Parse item) {
        mVod.selectParse(item);
    }

    @Override
    public void onSpeedUp() {
        if (!player().isPlaying()) return;
        if (mGestureSpeed != null) return;
        mGestureSpeed = player().getSpeed();
        mSpeedHintBackground = mBinding.widget.message.getBackground();
        mBinding.widget.message.setBackground(null);
        PlaybackAction.showSpeedPress(mBinding.widget.message, player().setSpeed(2.0f));
    }

    @Override
    public void onSpeedEnd() {
        PlaybackAction.hideSpeedHint(mBinding.widget.message);
        if (mGestureSpeed != null) player().setSpeed(mGestureSpeed);
        restoreSpeedHintBackground();
        mGestureSpeed = null;
    }

    private void restoreSpeedHintBackground() {
        if (mSpeedHintBackground == null) return;
        mBinding.widget.message.setBackground(mSpeedHintBackground);
        mSpeedHintBackground = null;
    }

    @Override
    public void onBright(int progress) {
        mBinding.widget.bright.setVisibility(View.VISIBLE);
        mBinding.widget.brightProgress.setProgress(progress);
        if (progress < 35) mBinding.widget.brightIcon.setImageResource(R.drawable.ic_widget_bright_low);
        else if (progress < 70) mBinding.widget.brightIcon.setImageResource(R.drawable.ic_widget_bright_medium);
        else mBinding.widget.brightIcon.setImageResource(R.drawable.ic_widget_bright_high);
    }

    @Override
    public void onVolume(int progress) {
        mBinding.widget.volume.setVisibility(View.VISIBLE);
        mBinding.widget.volumeProgress.setProgress(progress);
        if (progress < 35) mBinding.widget.volumeIcon.setImageResource(R.drawable.ic_widget_volume_low);
        else if (progress < 70) mBinding.widget.volumeIcon.setImageResource(R.drawable.ic_widget_volume_medium);
        else mBinding.widget.volumeIcon.setImageResource(R.drawable.ic_widget_volume_high);
    }

    @Override
    public void onFlingUp() {
        if (mEpisodeAdapter.getItemCount() == 1) onRefresh();
        else mVod.nextEpisode(true);
    }

    @Override
    public void onFlingDown() {
        if (mEpisodeAdapter.getItemCount() == 1) onRefresh();
        else mVod.prevEpisode(true);
    }

    @Override
    public void onSeeking(long time) {
        if (!isVisible(mBinding.control.getRoot())) showControl();
        App.removeCallbacks(mR1);
        mBinding.widget.action.setImageResource(time > 0 ? R.drawable.ic_widget_forward : R.drawable.ic_widget_rewind);
        mBinding.widget.time.setText(player().getPositionTime(time));
        mBinding.widget.seek.setVisibility(View.VISIBLE);
        hideProgress();
    }

    @Override
    public void onSeekEnd(long time) {
        if (mQuality != null) mQuality.seek(qualityNow());
        seekTo(time);
    }

    @Override
    public void onSingleTap() {
        if (isVisible(mBinding.control.getRoot())) hideControl();
        else showControl();
    }

    @Override
    public void onDoubleTap() {
        if (isLock()) return;
        if (!isFullscreen()) {
            enterFullscreen();
        } else if (player().isPlaying()) {
            showControl();
            onPaused();
        } else {
            hideControl();
            onPlay();
        }
    }

    @Override
    public void onTouchEnd() {
        if (isVisible(mBinding.control.getRoot())) setR1Callback();
        mBinding.widget.seek.setVisibility(View.GONE);
        mBinding.widget.bright.setVisibility(View.GONE);
        mBinding.widget.volume.setVisibility(View.GONE);
        PlaybackAction.hideSpeedHint(mBinding.widget.message);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && requestCode == 1001) PlaybackIntent.onExternalResult(data, service()::dispatchNext, controller()::seekTo);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (isRedirect()) return;
        if (isLock()) App.post(this::onLock, 500);
        if (service() != null && player().haveTrack(C.TRACK_TYPE_VIDEO)) mPiP.enter(this, player().getVideoWidth(), player().getVideoHeight(), getScale());
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPictureInPictureMode, @NonNull Configuration newConfig) {
        super.onPictureInPictureModeChanged(inPictureInPictureMode, newConfig);
        if (!isBindingOwner()) return;
        if (inPictureInPictureMode) onEnterPictureInPicture();
        else onExitPictureInPicture();
    }

    private void onEnterPictureInPicture() {
        if (mWebControls != null) mWebControls.setVisible(false);
        if (!isFullscreen()) setVideoView(true);
        dismissDialogs();
        hideControl();
        hideDanmaku();
    }

    private void onExitPictureInPicture() {
        if (mWebControls != null) mWebControls.setVisible(true);
        if (!isFullscreen()) setVideoView(false);
        syncDanmakuEnabled();
        if (isStop()) finish();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updatePlaybackLayout();
        if (isAutoRotate() && newConfig.orientation == Configuration.ORIENTATION_PORTRAIT && !isRotate() && !isLock()) exitFullscreen();
        if (isFullscreen()) Util.hideSystemUI(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (isFullscreen() && hasFocus && !Util.isFullscreen(this)) Util.hideSystemUI(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mWebControls != null) mWebControls.start();
        else attachWebControls();
        if (mDetailControls != null) mDetailControls.start();
        if (mQuality != null) mQuality.resume(qualityNow());
        mClock.stop().start();
        setAudioOnly(false);
        setStop(false);
    }

    @Override
    protected void onStop() {
        endWebGesture();
        if (mWebControls != null) mWebControls.stop();
        if (mDetailControls != null) mDetailControls.stop();
        if (mQuality != null) mQuality.pause(qualityNow());
        finishQuality(false);
        super.onStop();
        saveHistory(false);
        if (PlayerSetting.isBackgroundOff()) mClock.stop();
        if (!isAudioOnly()) setStop(true);
    }

    @Override
    protected void onBackInvoked() {
        if (mDetailControls != null && mDetailControls.closePanel()) return;
        if (webControlsActive() && mWebControls.closePanel()) return;
        if (webControlsActive() && isFullscreen()) { exitFullscreen(); return; }
        if (isVisible(mBinding.control.getRoot())) {
            hideControl();
        } else if (isFullscreen() && !isLock()) {
            exitFullscreen();
        } else if (!isLock()) {
            stopSourceSearch();
            stopRouteLoader();
            mViewModel.stopSearch();
            if (isTaskRoot()) startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            super.onBackInvoked();
        }
    }

    @Override
    protected void onDestroy() {
        closeWoggDetails();
        mReactSearch.close();
        if (mReactCastStarted) com.fongmi.android.tv.dlna.DLNACastManager.get().release(this);
        if (mWebControls != null) mWebControls.close();
        if (mDetailControls != null) mDetailControls.close();
        finishQuality(false);
        if (mSourceDialog != null) mSourceDialog.dismiss();
        stopSourceSearch();
        stopRouteLoader();
        mClock.release();
        saveHistory(true);
        Timer.get().reset();
        DanmakuApi.cancel();
        RefreshEvent.keep();
        App.removeCallbacks(mR1, mR2, mR3, mR4);
        super.onDestroy();
    }
}
