package com.fongmi.android.tv.ui.activity;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;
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
import com.fongmi.android.tv.playback.PlaybackSources;
import com.fongmi.android.tv.model.VodDetails;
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
import com.fongmi.android.tv.ui.custom.PlaybackGestureFeedback;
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
import com.fongmi.android.tv.webui.NativeAppActivity;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Objects;

public class VideoActivity extends PlaybackActivity implements Clock.Callback, CustomKeyDown.Listener, ControlDialog.Listener, ParseDialog.Listener, VodPlaybackHost, FlagAdapter.OnClickListener, EpisodeAdapter.OnClickListener, QualityAdapter.OnClickListener, QuickAdapter.OnClickListener, CastDialog.Listener, InfoDialog.Listener {

    @Override
    protected boolean customWall() { return false; }

    private ActivityVideoBinding mBinding;
    private boolean mDescriptionExpanded;
    private VideoViewModel mViewModel;
    private VodPlaybackController mVod;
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
    private AutoCloseable mWoggDetails;
    private long mScanGeneration;
    private String mScanReadyIdentity = "";
    private record RouteDetail(List<Flag> flags, String status) {}
    private CustomKeyDown mKeyDown;
    private PlaybackGestureFeedback mFeedback;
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
    private boolean mBuffering;
    private Intent inlineIntent = new Intent();
    private androidx.lifecycle.ViewModelStore inlineStore;
    private List<QuickAdapter.Route> inlineRoutes = List.of();

    private Intent videoIntent() {
        return deferredContent() ? inlineIntent : getIntent();
    }

    protected final View createInlinePlayer(Intent request) {
        inlineIntent = request;
        inlineStore = new androidx.lifecycle.ViewModelStore();
        View root = getBinding().getRoot();
        initView(null);
        initEvent();
        mClock.start();
        return root;
    }

    protected final boolean handlePlayerBack() {
        if (mBinding == null) return false;
        if (mBinding.playbackFrame.isDrawerVisible(mBinding.sidebar)) mBinding.playbackFrame.closeDrawer(mBinding.sidebar);
        else if (isLock()) showControl();
        else if (isFullscreen()) exitFullscreen();
        else return false;
        return true;
    }

    protected void emitPlayerState(List<QuickAdapter.Route> routes, String key, String id, String flag, Episode episode, boolean favorite) {}

    protected final void refreshInlinePreference(String key) {
        if (mBinding == null || mHistory == null || !isBindingOwner()) return;
        switch (key) {
            case "favorite" -> checkKeepImg();
            case "speed" -> player().setSpeed(SpeedSetting.getPlayback());
            case "scale" -> onScale(PlayerSetting.getScale());
            case "autoNext" -> setAutoNext(PlayerSetting.isAutoNext());
            case "danmakuShow", "danmakuLoad" -> {
                syncDanmakuEnabled();
                checkDanmakuImg();
            }
            default -> { return; }
        }
        checkControl();
    }

    protected final void selectPlayback(org.json.JSONObject selection) {
        if (mBinding == null || mVod == null || !isBindingOwner()) throw new IllegalArgumentException("播放器尚未就绪");
        switch (selection.optString("mode")) {
            case "choose" -> showSourceDialog();
            case "switch" -> switchPlayback();
            case "episode" -> {
                if (mFlagAdapter.getItemCount() == 0) throw new IllegalStateException("线路加载中");
                String flag = mFlagAdapter.get(mFlagAdapter.getPosition()).getFlag();
                Episode episode = mEpisodeAdapter.getItems().stream()
                        .filter(item -> item.stableId(getKey(), getId(), flag).equals(selection.optString("episodeId")))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("选集已变化，请重新选择"));
                onItemClick(episode);
            }
            case "route" -> {
                QuickAdapter.Route route = inlineRoutes.stream()
                        .filter(item -> item.source().getSiteKey().equals(selection.optString("siteKey"))
                                && item.source().getId().equals(selection.optString("vodId"))
                                && (item.flag() == null ? "" : item.flag().getFlag()).equals(selection.optString("flag")))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("线路已变化，请重新选择"));
                onRouteClick(route);
            }
            default -> throw new IllegalArgumentException("不支持的播放操作");
        }
    }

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
        return Objects.toString(videoIntent().getStringExtra("name"), "");
    }

    private String getPic() {
        return Objects.toString(videoIntent().getStringExtra("pic"), "");
    }

    private String getMark() {
        return Objects.toString(videoIntent().getStringExtra("mark"), "");
    }

    private String getKey() {
        return Objects.toString(videoIntent().getStringExtra("key"), "");
    }

    private String getId() {
        return Objects.toString(videoIntent().getStringExtra("id"), "");
    }

    private boolean isSameVideo(Intent intent) {
        if (!TextUtils.isEmpty(intent.getStringExtra("reactSourceId")) || !TextUtils.isEmpty(intent.getStringExtra("reactEpisodeId"))) return false;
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
        return videoIntent().getBooleanExtra("collect", false);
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
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (deferredContent()) return;
        if (TextUtils.isEmpty(intent.getStringExtra("id"))) return;
        if (isSameVideo(intent)) {
            setIntent(intent);
            readSourceChoices(false);
            refreshWoggDetail(getKey(), getId());
            return;
        }
        mBinding.playbackFrame.closeDrawer(mBinding.sidebar, false);
        if (isFullscreen()) exitFullscreen();
        mBinding.swipeLayout.setRefreshing(true);
        saveHistory(true);
        if (isAudioOnly()) {
            if (isBindingOwner()) stopPlaybackForRefresh();
            setAudioOnly(false);
        }
        mVod.reset();
        setIntent(intent);
        mBinding.windowTitle.setText(getName());
        mBinding.windowEpisode.setText("");
        readSourceChoices();
        updateNavigationKey();
        checkControl();
        setOrient();
        checkId();
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        if (!deferredContent()) ViewCompat.setOnApplyWindowInsetsListener(mBinding.getRoot(), (v, insets) -> setStatusBar(insets));
        mKeyDown = CustomKeyDown.create(this, mBinding.player);
        mFeedback = new PlaybackGestureFeedback(mBinding.widget.gesture);
        mKeyDown.setVodGestureSides();
        mBinding.playbackFrame.setScrimColor(0x59000000);
        mBinding.playbackFrame.setDrawerTitle(Gravity.END, getString(R.string.mq_vod_sidebar));
        mBinding.sidebar.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL) positionSidebarToggle(mBinding.playbackFrame.isDrawerOpen(view) ? 1f : 0f);
        });
        mBinding.playbackFrame.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(@NonNull View drawer) {
                mBinding.sidebarToggle.setContentDescription(getString(R.string.mq_vod_close_sidebar));
            }

            @Override
            public void onDrawerClosed(@NonNull View drawer) {
                mBinding.sidebarToggle.setContentDescription(getString(R.string.mq_vod_open_sidebar));
            }

            @Override
            public void onDrawerSlide(@NonNull View drawer, float offset) {
                drawer.setAlpha(0.65f + 0.35f * offset);
                positionSidebarToggle(offset);
                if (offset > 0 && isVisible(mBinding.control.getRoot())) hideControl();
            }
        });
        mBinding.windowTitle.setText(getName());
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
        checkId();
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    protected void initEvent() {
        mBinding.sidebarToggle.setOnClickListener(view -> {
            if (mBinding.playbackFrame.isDrawerVisible(mBinding.sidebar)) mBinding.playbackFrame.closeDrawer(mBinding.sidebar);
            else mBinding.playbackFrame.openDrawer(mBinding.sidebar);
        });
        mBinding.closeDrawer.setOnClickListener(view -> mBinding.playbackFrame.closeDrawer(mBinding.sidebar));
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
        mBinding.control.action.lines.setOnLongClickListener(view -> onChange());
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
        mBinding.control.action.episodes.setOnClickListener(view -> {
            if (hasSidebar()) mBinding.playbackFrame.openDrawer(mBinding.sidebar);
            else onEpisodes();
        });
        mBinding.control.action.lines.setOnClickListener(view -> {
            hideControl();
            showSourceDialog();
        });
        mBinding.control.action.speed.setOnLongClickListener(view -> onSpeedLong());
        mBinding.control.action.ending.setOnLongClickListener(view -> onEndingReset());
        mBinding.control.action.opening.setOnLongClickListener(view -> onOpeningReset());
        mBinding.playbackTouch.setOnTouchListener((view, event) -> mKeyDown.onTouchEvent(event));
        mBinding.control.getRoot().setOnTouchListener((view, event) -> mKeyDown.onTouchEvent(event));
        mBinding.swipeLayout.setOnRefreshListener(this::onSwipeRefresh);
    }

    private WindowInsetsCompat setStatusBar(WindowInsetsCompat insets) {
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

    private boolean hasSidebar() {
        return mBinding.swipeLayout.getParent() == mBinding.sidebar;
    }

    private void positionSidebarToggle(float offset) {
        int direction = mBinding.playbackFrame.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1 : 1;
        mBinding.sidebarToggle.setTranslationX(-direction * mBinding.sidebar.getWidth() * offset);
        mBinding.sidebarToggle.setScaleX(direction);
        mBinding.sidebarToggle.setImageLevel(offset < 0.5f ? 0 : 10000);
    }

    private void updateDrawerLock() {
        boolean enabled = hasSidebar() && !isLock() && !isInPictureInPictureMode();
        mBinding.sidebarToggle.setVisibility(enabled ? View.VISIBLE : View.GONE);
        View right = mBinding.control.right.getRoot();
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) right.getLayoutParams();
        int inset = getResources().getDimensionPixelSize(R.dimen.mq_vod_inset);
        params.setMarginEnd(enabled ? inset + getResources().getDimensionPixelSize(R.dimen.mq_vod_toggle_width) : inset);
        right.setLayoutParams(params);
        mBinding.playbackFrame.setDrawerLockMode(enabled ? DrawerLayout.LOCK_MODE_UNLOCKED
                : DrawerLayout.LOCK_MODE_LOCKED_CLOSED, Gravity.END);
    }

    private void updatePlaybackLayout() {
        Configuration window = getResources().getConfiguration();
        int width = window.screenWidthDp;
        boolean pip = isInPictureInPictureMode();
        boolean wide = !pip && width >= 600 && width > window.screenHeightDp && (!deferredContent() || isFullscreen());
        boolean windowed = !isFullscreen() && !pip && !deferredContent();
        if (windowed || deferredContent()) mBinding.getRoot().setTag(wide ? "land" : "port");
        mBinding.statusBar.setVisibility(windowed ? View.VISIBLE : View.GONE);
        mBinding.windowInfo.setVisibility(windowed && wide ? View.VISIBLE : View.GONE);

        // Move only the details, never the player surface. Both layouts share selection and scroll state.
        if (wide != hasSidebar()) {
            mBinding.playbackFrame.closeDrawer(mBinding.sidebar, false);
            ((ViewGroup) mBinding.swipeLayout.getParent()).removeView(mBinding.swipeLayout);
            LinearLayout host = wide ? mBinding.sidebar : mBinding.getRoot();
            host.addView(mBinding.swipeLayout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
        if (wide) {
            ViewGroup.LayoutParams panel = mBinding.sidebar.getLayoutParams();
            panel.width = ResUtil.dp2px(Math.min(400, Math.max(300, width * 2 / 5)));
            mBinding.sidebar.setLayoutParams(panel);
        }
        updateDrawerLock();
        mBinding.swipeLayout.setVisibility(wide || windowed ? View.VISIBLE : View.GONE);

        // DrawerLayout requires exact bounds even during the first measurement pass.
        boolean inline = windowed && !wide;
        int height = inline ? ResUtil.dp2px(Math.max(160, Math.min(width * 10 / 16, window.screenHeightDp * 2 / 5))) : 0;
        LinearLayout.LayoutParams frame = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height, inline ? 0 : 1);
        mBinding.playbackStage.setLayoutParams(frame);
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
            if (right - left != oldRight - oldLeft) view.post(mQuickAdapter::notifyDataSetChanged);
        });
        mBinding.episode.setHasFixedSize(true);
        mBinding.episode.setItemAnimator(null);
        mBinding.episode.setLayoutManager(new GridLayoutManager(this, 5));
        mBinding.episode.addItemDecoration(new SpaceItemDecoration(5, 8));
        mBinding.episode.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            // DrawerLayout suppresses nested layout requests while laying out a resized panel.
            if (right - left != oldRight - oldLeft) view.post(() -> {
                if (mBinding != null && view == mBinding.episode) updateEpisodeGrid(mEpisodeAdapter.getItems());
            });
        });
        mBinding.episode.setAdapter(mEpisodeAdapter = new EpisodeAdapter(this, ViewType.GRID));
        mBinding.quality.setHasFixedSize(true);
        mBinding.quality.setItemAnimator(null);
        mBinding.quality.addItemDecoration(new SpaceItemDecoration(8));
        mBinding.quality.setAdapter(mQualityAdapter = new QualityAdapter(this));
    }

    private void setVideoView() {
        renderAutoNext();
        mBinding.control.action.autoNext.setOnClickListener(view -> setAutoNext(!PlayerSetting.isAutoNext()));
        mBinding.control.action.danmaku.setVisibility(DanmakuSetting.isLoad() ? View.VISIBLE : View.GONE);
        mBinding.video.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> mPiP.update(this, view));
    }

    private void setAutoNext(boolean enabled) {
        mVod.setAutoNext(enabled);
        renderAutoNext();
    }

    private void renderAutoNext() {
        int option = PlayerSetting.isAutoNext() ? R.string.setting_on : R.string.setting_off;
        mBinding.control.action.autoNext.setText(getString(R.string.play_auto_next, getString(option)));
    }

    private void setViewModel() {
        androidx.lifecycle.ViewModelStoreOwner owner = deferredContent() ? () -> inlineStore : this;
        mViewModel = new ViewModelProvider(owner).get(VideoViewModel.class);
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
        videoIntent().putExtra("id", id);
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
        return mBinding == null || isFinishing() || isDestroyed();
    }

    @Override
    public boolean isPlayerEmpty() {
        return player().isEmpty();
    }

    @Override
    public boolean isRepeatOne() {
        return service() != null && player().isRepeatOne();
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
        videoIntent().putExtra("key", SiteApi.PUSH).putExtra("id", id);
    }

    @Override
    public void onPlaybackRequested() {
        showProgress();
    }

    @Override
    public void prepareSource(Vod item) {
        mScanReadyIdentity = "";
        videoIntent().putExtra("key", item.getSiteKey());
        videoIntent().putExtra("id", item.getId());
        videoIntent().putExtra("name", item.getName());
        updateSourceChoices();
        setEpisodeAdapter(List.of());
        renderFlags(List.of());
        setQualityVisible(false);
        mBinding.swipeLayout.setRefreshing(true);
        mBinding.swipeLayout.setEnabled(false);
        if (!mDetailPresented) putPic(videoIntent(), item.getPic());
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
            mDescriptionExpanded = true;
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
        if (deferredContent()) renderRouteChoices();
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
        PlaybackSources.save(VodConfig.getCid(), getName(), new ArrayList<>(mSourceChoices.values()));
    }

    @Override
    public List<Vod> cachedSources() {
        return new ArrayList<>(mSourceChoices.values());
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
            mScanReadyIdentity = "";
            observeWoggDetails();
        }
        for (Vod item : PlaybackSources.available(videoIntent(), getName()))
            mSourceChoices.putIfAbsent(sourceIdentity(item), item);
        updateSourceChoices();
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
        }));
    }

    private void applyPendingScanDetail() {
        String identity = getKey() + "\u0000" + getId();
        if (!identity.equals(mScanReadyIdentity) || !mDetailPresented || mHistory == null || mVod == null) return;
        Vod pending = mPendingScanDetails.remove(identity);
        if (pending != null && !pending.getFlags().isEmpty()) mVod.mergeDetailUpdate(pending);
    }

    private void refreshWoggDetail(String siteKey, String vodId) {
        com.fongmi.android.tv.api.netdisk.WoggSpider.refresh(siteKey, vodId);
    }

    private void closeWoggDetails() {
        ++mScanGeneration;
        if (mWoggDetails == null) return;
        try { mWoggDetails.close(); }
        catch (Exception error) { android.util.Log.w("WoggScan", "Cannot close detail observer", error); }
        mWoggDetails = null;
    }

    private void discoverSources() {
        String title = PlaybackSources.title(getName());
        if (title.isEmpty() || SiteApi.PUSH.equals(getKey())) return;
        int cid = VodConfig.getCid();
        mSourceSearch = new AllSourcesSearch(getName(), true, new SearchSession.Listener<>() {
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

        renderRouteChoices();
        loadSourceRoutes();
        int visibility = mSourceChoices.isEmpty() ? View.GONE : View.VISIBLE;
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
        String flag = mFlagAdapter.getItemCount() == 0 ? "" : mFlagAdapter.get(mFlagAdapter.getPosition()).getFlag();
        if (deferredContent()) {
            inlineRoutes = routes;
            emitPlayerState(routes, getKey(), getId(), flag, mEpisodeAdapter.isEmpty() ? null : mEpisodeAdapter.getActivated(),
                    mBinding.control.keep.isSelected());
        }
        mQuickAdapter.setItems(routes, getKey(), getId(), flag);
        if (mSourceDialogAdapter != null) mSourceDialogAdapter.setItems(routes, getKey(), getId(), flag);
    }

    private void showSourceDialog() {
        if (mSourceDialog != null && mSourceDialog.isShowing()) return;
        // Only an explicit request for alternatives can expand discovery during healthy playback.
        if (mSourceChoices.size() < 2 && mSourceSearch == null) discoverSources();
        mSourceStatus.values().removeIf("点击加载"::equals);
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
                ResUtil.dp2px(Math.max(1, (mSourceDialogAdapter.getItemCount() + 1) / 2) * 52 + 8));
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
        loadSourceRoutes();
        if (mSourceDialog.getWindow() != null) {
            boolean side = ResUtil.isLand(this);
            int width = Math.min(getResources().getDisplayMetrics().widthPixels, ResUtil.dp2px(side ? 420 : 640));
            mSourceDialog.getWindow().setGravity(side ? Gravity.END : Gravity.BOTTOM);
            mSourceDialog.getWindow().setDimAmount(0.15f);
            mSourceDialog.getWindow().setLayout(width, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void loadSourceRoutes() {
        loadSourceRoutes(null);
    }

    private void loadSourceRoutes(Vod requested) {
        if (mRouteLoader != null || isFinishing() || isDestroyed()) return;
        List<Vod> pending = new ArrayList<>();
        for (Vod item : mSourceChoices.values()) {
            if (item.getSiteKey().equals(getKey()) && item.getId().equals(getId())) continue;
            if (!mSourceStatus.containsKey(sourceIdentity(item))) pending.add(item);
        }
        if (pending.isEmpty()) return;
        for (Vod item : pending) mSourceStatus.put(sourceIdentity(item), "加载中");
        boolean showAll = mSourceDialog != null;
        var model = mViewModel;
        mRouteLoader = new SearchCoordinator<>(3, App::post);
        mRouteLoader.start(pending, 15000, source -> () -> {
            try {
                if (!showAll && requested != source) {
                    var saved = VodDetails.cached(source.getSite(), source.getId());
                    if (saved == null) return new RouteDetail(List.of(), "点击加载");
                    return new RouteDetail(saved.result().getVod().getFlags(), saved.requestMs() + " ms");
                }
                List<Flag> flags = model.routeDetail(source.getSiteKey(), source.getId()).getVod().getFlags();
                long latency = model.routeLatency(source.getSiteKey(), source.getId());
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
                if (showAll || requested == source) refreshWoggDetail(source.getSiteKey(), source.getId());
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
            if (mRouteLoader != null) return;
            mSourceStatus.remove(sourceIdentity(route.source()));
            loadSourceRoutes(route.source());
            renderRouteChoices();
        } else if (route.source().getSiteKey().equals(getKey()) && route.source().getId().equals(getId())) {
            mVod.selectFlag(route.flag());
        } else mVod.selectSource(route.source(), route.flag());
    }

    private void updateSwitchPlayback() {
        boolean available = mSourceChoices.size() > 1 || mFlagAdapter.getItemCount() > 1;
        mBinding.switchPlay.setVisibility(available ? View.VISIBLE : View.GONE);
        mBinding.control.action.lines.setVisibility(isFullscreen() && available ? View.VISIBLE : View.GONE);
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
        mBinding.control.title.setText(TextUtils.isEmpty(metadata.title) ? metadata.displayTitle : metadata.title);
        // VodPlaybackMedia stores the episode label in the artist field.
        int visibility = TextUtils.isEmpty(metadata.artist) ? View.GONE : View.VISIBLE;
        mBinding.control.episodeName.setText(metadata.artist);
        mBinding.control.episodeName.setVisibility(visibility);
        if (!TextUtils.isEmpty(mBinding.control.title.getText())) mBinding.windowTitle.setText(mBinding.control.title.getText());
        mBinding.windowEpisode.setText(metadata.artist);
        mBinding.currentEpisode.setText(metadata.artist);
        mBinding.currentEpisode.setVisibility(visibility);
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
        finishPlayback();
    }

    private void checkId() {
        Intent request = videoIntent();
        mVod.checkId(request.getStringExtra("reactSourceId"), request.getStringExtra("reactEpisodeId"));
        request.removeExtra("reactSourceId");
        request.removeExtra("reactEpisodeId");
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
        view.setLinkTextColor(com.fongmi.android.tv.ui.AppPalette.color(this, R.attr.mqAccent));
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
        if (hasSidebar()) mBinding.playbackFrame.closeDrawer(mBinding.sidebar);
        if (item.isSelected()) return;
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

    private void updateEpisodeGrid(List<Episode> items) {
        int width = mBinding.episode.getWidth();
        if (items.isEmpty()) return;
        if (width == 0) width = getResources().getDisplayMetrics().widthPixels;
        int columns = EpisodeAdapter.columns(items, width);
        GridLayoutManager grid = (GridLayoutManager) mBinding.episode.getLayoutManager();
        if (grid.getSpanCount() != columns) {
            grid.setSpanCount(columns);
            mBinding.episode.removeItemDecorationAt(0);
            mBinding.episode.addItemDecoration(new SpaceItemDecoration(columns, 8));
        }
        int rows = Math.min(5, (items.size() + columns - 1) / columns);
        ViewGroup.LayoutParams params = mBinding.episode.getLayoutParams();
        int height = ResUtil.dp2px(rows * 52 - 8);
        if (params.height == height) return;
        params.height = height;
        mBinding.episode.setLayoutParams(params);
    }

    private void setEpisodeAdapter(List<Episode> items) {
        mBinding.episodeCount.setText(getString(R.string.phone_playback_episode_count, items.size()));
        updateEpisodeGrid(items);
        mBinding.control.action.episodes.setVisibility(isFullscreen() && items.size() > 1 ? View.VISIBLE : View.GONE);
        mBinding.control.next.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.control.prev.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.reverse.setText(mHistory != null && mHistory.isRevSort() ? R.string.mq_vod_forward : R.string.mq_vod_reverse);
        mBinding.reverse.setVisibility(items.size() < 2 ? View.GONE : View.VISIBLE);
        mBinding.episode.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.more.setVisibility(items.size() < 10 ? View.GONE : View.VISIBLE);
        mEpisodeAdapter.addAll(items);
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
        if (isLand()) onEpisodes();
        else EpisodeGridDialog.create().reverse(mHistory.isRevSort()).episodes(mEpisodeAdapter.getItems()).show(this);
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
        else finishPlayback();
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
        if (deferredContent()) renderRouteChoices();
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
        updateDrawerLock();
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
        mBinding.control.action.speed.setText(SpeedSetting.format(player().getSpeed()));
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
        hideControl();
        EpisodeListDialog.create().episodes(mEpisodeAdapter.getItems()).show(this);
    }

    private void onSwipeRefresh() {
        mViewModel.invalidateRouteDetail(getKey(), getId());
        mVod.requestDetail();
    }

    private void enterFullscreen() {
        if (isFullscreen()) return;
        if (isLand() && !player().isPortrait()) setTransition();
        setFullscreen(true);
        setRequestedOrientation(PlaybackOrientation.getEnterFullscreenOrientation(player().isPortrait()));
        mBinding.control.metadata.setVisibility(View.VISIBLE);
        setRotate(player().isPortrait());
        mKeyDown.resetScale();
        App.post(mR3, 2000);
        showControl();
    }

    private void exitFullscreen() {
        if (!isFullscreen()) return;
        if (isLand() && !player().isPortrait()) setTransition();
        setFullscreen(false);
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        if (!deferredContent()) mBinding.episode.postDelayed(() -> mBinding.episode.scrollToPosition(mEpisodeAdapter.getPosition()), 100);
        mBinding.control.metadata.setVisibility(View.GONE);
        mKeyDown.resetScale();
        App.post(mR3, 2000);
        setRotate(false);
        hideControl();
    }

    private void setTransition() {
        ChangeBounds transition = new ChangeBounds();
        transition.setDuration(150);
        TransitionManager.beginDelayedTransition(mBinding.getRoot(), transition);
    }

    private int getLockOrient() {
        return PlaybackOrientation.getLockOrientation(this, isLock(), isRotate(), isPort() && isAutoRotate());
    }

    private void showProgress() {
        if (!mBuffering) Traffic.reset();
        mBuffering = true;
        mBinding.progress.getRoot().setVisibility(View.VISIBLE);
        App.removeCallbacks(mR2);
        App.post(mR2, 0);
        hideError();
    }

    private void hideProgress() {
        mBuffering = false;
        mBinding.progress.getRoot().setVisibility(View.GONE);
        updateTransportControls();
        App.removeCallbacks(mR2);
        Traffic.reset();
    }

    private void showError(String text) {
        PlaybackAction.hideSpeedHint(mBinding.widget.message);
        mBinding.widget.error.setVisibility(View.VISIBLE);
        mBinding.widget.error.setText(R.string.phone_playback_try_line);
        hideProgress();
    }

    private void hideError() {
        mBinding.widget.error.setVisibility(View.GONE);
        mBinding.widget.error.setText("");
        updateTransportControls();
    }

    private void updateTransportControls() {
        boolean obscured = isLock() || mBuffering || isVisible(mBinding.widget.error);
        mBinding.control.transport.setVisibility(obscured ? View.GONE : View.VISIBLE);
    }

    private void syncDanmakuEnabled() {
        player().setDanmakuEnabled(DanmakuSetting.isShow());
    }

    private void hideDanmaku() {
        player().setDanmakuEnabled(false);
    }

    private void updateClockVisibility() {
        boolean visible = isFullscreen() && getResources().getConfiguration().screenWidthDp >= 600;
        mBinding.control.clock.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void showControl() {
        if (service() == null || isInPictureInPictureMode() || mBinding.playbackFrame.isDrawerVisible(mBinding.sidebar)) return;
        mBinding.control.danmaku.setVisibility(isLock() || !player().haveDanmaku() ? View.GONE : View.VISIBLE);
        mBinding.control.setting.setVisibility(mHistory == null ? View.GONE : View.VISIBLE);
        mBinding.control.right.rotate.setVisibility(isFullscreen() && !isLock() ? View.VISIBLE : View.GONE);
        mBinding.control.keep.setVisibility(mHistory == null || (deferredContent() && !isFullscreen()) ? View.GONE : View.VISIBLE);
        updateClockVisibility();
        mBinding.control.action.speed.setText(SpeedSetting.format(player().getSpeed()));
        mBinding.control.action.speed.setVisibility(player().isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.control.action.reset.setVisibility(isFullscreen() && mHistory != null ? View.VISIBLE : View.GONE);
        mBinding.control.action.episodes.setVisibility(isFullscreen() && mEpisodeAdapter.getItemCount() > 1 ? View.VISIBLE : View.GONE);
        updateSwitchPlayback();
        mBinding.control.right.lock.setVisibility(isFullscreen() ? View.VISIBLE : View.GONE);
        mBinding.control.action.parse.setVisibility(isUseParse() && !isFullscreen() ? View.VISIBLE : View.GONE);
        mBinding.control.info.setVisibility(player().isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.control.cast.setVisibility(player().isEmpty() ? View.GONE : View.VISIBLE);
        updateTransportControls();
        mBinding.control.bottom.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.top.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.getRoot().bringToFront();
        PlaybackBar.show(mBinding.control.getRoot());
        setR1Callback();
    }

    private void hideControl() {
        PlaybackBar.hide(mBinding.control.getRoot());
        App.removeCallbacks(mR1);
    }

    private void dismissDialogs() {
        for (Fragment fragment : getSupportFragmentManager().getFragments()) if (fragment instanceof DialogFragment dialog) dialog.dismiss();
    }

    private void setTraffic() {
        if (!mBuffering) return;
        String speed = Traffic.getSpeed();
        mBinding.progress.traffic.setText(speed);
        mBinding.progress.traffic.setVisibility(speed.isEmpty() ? View.GONE : View.VISIBLE);
        App.post(mR2, 1000);
    }

    private void setOrient() {
        if (!isFullscreen() && !isLock()) setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private void setR1Callback() {
        App.removeCallbacks(mR1);
        if (isBarHeld() || isScrubbing() || !isVisible(mBinding.control.getRoot())) return;
        App.post(mR1, PlaybackBar.IDLE_MS);
    }

    @Override
    protected void onBarInteractionChanged(boolean held) {
        if (mBinding == null) return;
        if (held) App.removeCallbacks(mR1);
        else if (isVisible(mBinding.control.getRoot())) setR1Callback();
    }

    private void setArtwork(String url) {
        mHistory.setVodPic(url);
        setArtwork();
    }

    private void setArtwork() {
        PlayerView target = mBinding.player;
        ImgUtil.load(this, mHistory.getVodPic(), new CustomTarget<>() {
            @Override
            public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
                target.setDefaultArtwork(resource);
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                target.setDefaultArtwork(errorDrawable);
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
        boolean kept = Keep.find(getHistoryKey()) != null;
        mBinding.control.keep.setImageResource(kept ? R.drawable.ic_control_keep_on : R.drawable.ic_control_keep_off);
        mBinding.control.keep.setSelected(kept);
    }

    private void checkLockImg() {
        mBinding.control.right.lock.setContentDescription(getString(isLock() ? R.string.mq_unlock_controls : R.string.mq_lock_controls));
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
            finishPlayback();
        }

        @Override
        public void onReplay() {
            VideoActivity.this.onReplay();
        }

        @Override
        public void onAudio() {
            setAudioOnly(true);
            Util.moveToBackground(VideoActivity.this);
        }
    };

    @Override
    protected String getPlaybackKey() {
        return getHistoryKey();
    }

    @Override
    protected void onPrepare() {
        renderAutoNext();
        checkControl();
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
                showProgress();
                mClock.setCallback(null);
                break;
            case Player.STATE_READY:
                hideProgress();
                checkControl();
                player().reset();
                mClock.setCallback(this);
                break;
            case Player.STATE_ENDED:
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
        if (isPlaying || isPaused()) updatePlayControl(isPlaying);
    }

    private void updatePlayControl(boolean isPlaying) {
        mBinding.control.play.setContentDescription(getString(isPlaying ? R.string.pause : R.string.play));
        mBinding.control.play.setImageResource(isPlaying ? androidx.media3.ui.R.drawable.exo_icon_pause : androidx.media3.ui.R.drawable.exo_icon_play);
        mPiP.update(this, isPlaying);
    }

    @Override
    protected void onSizeChanged(VideoSize size) {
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
        if (mBinding == null) return;
        if (isRedirect()) return;
        ReceiveDialog.create().event(event).show(this);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        if (mBinding == null) return;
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
        if (isFullscreen() && !isRotate() && player().isPortrait()) {
            setRequestedOrientation(PlaybackOrientation.getPortraitVideoSizeOrientation());
            setRotate(true);
        } else if (isFullscreen() && isRotate() && player().isLandscape()) {
            setRequestedOrientation(PlaybackOrientation.getLandscapeVideoSizeOrientation());
            setRotate(false);
        }
    }

    private void setTrackVisible() {
        PlaybackAction.setTracks(player(), mBinding.control.action.text, mBinding.control.action.audio, mBinding.control.action.video);
    }

    private void setMediaOptionVisible() {
        PlaybackAction.setMediaOptions(player(), mBinding.control.action.edition, mBinding.control.action.chapter);
    }

    private void onPaused() {
        controller().pause();
        showControl();
    }

    private void onPlay() {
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
        updatePlaybackLayout();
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
        if (!isBindingOwner()) return;
        PlaybackAction.hideSpeedHint(mBinding.widget.message);
        mFeedback.startSpeed(player());
    }

    @Override
    public void onSpeedEnd() {
        mFeedback.restoreSpeed(isBindingOwner() ? player() : null);
    }

    @Override
    public void onBright(int progress) {
        mFeedback.brightness(progress);
    }

    @Override
    public void onVolume(int progress) {
        mFeedback.volume(progress);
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
        if (!isBindingOwner()) return;
        if (!isVisible(mBinding.control.getRoot())) showControl();
        App.removeCallbacks(mR1);
        mFeedback.seek(time, player().getPositionTime(time));
        hideProgress();
    }

    @Override
    public void onSeekEnd(long time) {
        if (!isBindingOwner() || controller() == null) return;
        seekTo(time);
    }

    @Override
    public void onSingleTap() {
        if (isVisible(mBinding.control.getRoot())) hideControl();
        else showControl();
    }

    @Override
    public void onDoubleTap() {
        if (isLock() || service() == null || controller() == null) return;
        if (player().isPlaying()) {
            onPaused();
        } else if (player().isEmpty()) {
            onRefresh();
        } else {
            hideControl();
            onPlay();
        }
    }

    @Override
    public void onTouchEnd() {
        if (isVisible(mBinding.control.getRoot())) setR1Callback();
        mFeedback.hide();
    }

    @Override
    protected void onPause() {
        if (mKeyDown != null) mKeyDown.cancelGesture();
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (service() != null && resultCode == RESULT_OK && requestCode == 1001) PlaybackIntent.onExternalResult(data, service()::dispatchNext, controller()::seekTo);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (mBinding == null) return;
        if (isRedirect()) return;
        if (isLock()) {
            var binding = mBinding;
            App.post(() -> { if (mBinding == binding && isLock()) onLock(); }, 500);
        }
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
        setAudioOnly(false);
        updatePlaybackLayout();
        dismissDialogs();
        hideControl();
        hideDanmaku();
    }

    private void onExitPictureInPicture() {
        updatePlaybackLayout();
        syncDanmakuEnabled();
        if (isStop()) finishPlayback();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mBinding == null) return;
        updateClockVisibility();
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
        if (mBinding == null) return;
        mClock.stop().start();
        setStop(false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mBinding == null) return;
        saveHistory(false);
        if (PlayerSetting.isBackgroundOff()) mClock.stop();
        if (!isAudioOnly()) setStop(true);
    }

    @Override
    protected void onBackInvoked() {
        if (mBinding.playbackFrame.isDrawerVisible(mBinding.sidebar)) {
            mBinding.playbackFrame.closeDrawer(mBinding.sidebar);
        } else if (isVisible(mBinding.control.getRoot())) {
            hideControl();
        } else if (isFullscreen() && !isLock()) {
            exitFullscreen();
        } else if (!isLock()) {
            stopSourceSearch();
            stopRouteLoader();
            mViewModel.stopSearch();
            if (isTaskRoot()) startActivity(new Intent(this, NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            super.onBackInvoked();
        }
    }

    protected final void disposeVod() {
        if (mBinding == null) return;
        if (deferredContent() && isFullscreen()) exitFullscreen();
        if (mKeyDown != null) mKeyDown.cancelGesture();
        closeWoggDetails();
        if (mSourceDialog != null) mSourceDialog.dismiss();
        stopSourceSearch();
        stopRouteLoader();
        if (mClock != null) mClock.release();
        if (mViewModel != null) mViewModel.stopSearch();
        saveHistory(true);
        Timer.get().reset();
        DanmakuApi.cancel();
        RefreshEvent.keep();
        App.removeCallbacks(mR1, mR2, mR3, mR4);
        releasePlayback();
        if (inlineStore != null) inlineStore.clear();
        inlineStore = null;
        inlineRoutes = List.of();
        inlineIntent = new Intent();
        mBinding = null;
        mHistory = null;
        mViewModel = null;
        mVod = null;
        mKeyDown = null;
        mQuickAdapter = null;
        mFlagAdapter = null;
        mEpisodeAdapter = null;
        mQualityAdapter = null;
        mSourceDialog = null;
        mSourceDialogAdapter = null;
        mSourceChoices.clear();
        mSourceFlags.clear();
        mSourceStatus.clear();
        mPendingScanDetails.clear();
        mFeedback = null;
        mClock = null;
        mPiP = null;
        fullscreen = rotate = useParse = mBuffering = false;
    }

    @Override
    protected void onDestroy() {
        disposeVod();
        super.onDestroy();
    }
}
