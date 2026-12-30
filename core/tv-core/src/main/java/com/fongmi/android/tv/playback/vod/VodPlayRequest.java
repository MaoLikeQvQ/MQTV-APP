package com.fongmi.android.tv.playback.vod;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.player.PlaybackPreset;
import com.fongmi.android.tv.player.extractor.Source;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Sniffer;
import com.fongmi.android.tv.utils.Task;

import java.util.regex.PatternSyntaxException;

public final class VodPlayRequest {

    private final String flag;
    private final String key;
    private final String id;
    private final boolean replay;
    private VodResumeCache cache;
    private String pendingUrl;
    private boolean cached;
    private boolean bypassCache;

    private VodPlayRequest(String key, String flag, String id, boolean replay) {
        this.replay = replay;
        this.flag = flag == null ? "" : flag;
        this.key = key == null ? "" : key;
        this.id = id == null ? "" : id;
    }

    public static VodPlayRequest create(String key, Flag flag, Episode episode) {
        return create(key, flag, episode, false);
    }

    static VodPlayRequest create(String key, Flag flag, Episode episode, boolean replay) {
        return new VodPlayRequest(key, flag.getFlag(), episode.getUrl(), replay);
    }

    boolean isReplay() {
        return replay;
    }

    /** Called only for foreground requests on the resolver worker. CMS URLs already live in detail. */
    public Result resolve() throws Exception {
        Site site = VodConfig.get().getSite(key);
        if (site.getType() == 4 && !Setting.isIncognito() && site.getHeader().isEmpty()
                && id.matches("[a-zA-Z0-9._-]{1,128}")
                && site.getExt().isEmpty() && site.getClick().isEmpty() && site.getPlayUrl().isEmpty()
                && !SourcePolicy.netdiskSource(site.getName(), key, site.getApi())
                && !SourcePolicy.netdiskLine(flag) && !SourcePolicy.netdiskShare(id)
                && VodResumeCache.publicUrl(site.getApi(), false)) {
            Result result = new Result();
            result.setKey(key);
            result.setFlag(flag);
            result.setParse(0);
            VodConfig.ownerOf(site).bindPlayback(result, site);
            if (!result.requiresRepositoryNetwork() && !result.isUseParse()) {
                cache = new VodResumeCache(App.get().getCacheDir(), result.getCacheScope(), flag, id);
                if (bypassCache) cache.remove();
                String url = bypassCache ? null : cache.read(System.currentTimeMillis());
                if (url != null && !Setting.isIncognito() && site == VodConfig.get().getSite(key)) {
                    Source.get().stop();
                    result.setUrl(url);
                    cached = true;
                    return result;
                }
            }
        }
        Result fresh = SiteApi.playerContent(key, flag, id);
        if (cache != null && site == VodConfig.get().getSite(key) && !fresh.requiresRepositoryNetwork()
                && !fresh.hasMsg() && !fresh.hasPosition() && !fresh.hasArtwork() && !fresh.hasDesc()
                && fresh.getHeader().isEmpty() && fresh.getDrm() == null && fresh.getSubs().isEmpty()
                && fresh.getDanmaku().isEmpty() && fresh.getFormat() == null && fresh.getClick().isEmpty()
                && fresh.getPlayUrl().isEmpty() && fresh.getParse() == 0 && fresh.getJx() == 0
                && !fresh.isUseParse() && !fresh.getUrl().isMulti() && VodResumeCache.publicUrl(fresh.getRealUrl(), true)) {
            pendingUrl = fresh.getRealUrl();
        }
        return fresh;
    }

    // Resolution alone does not establish that a stream can be played. Wait for actual VOD progress.
    void confirmPlayback() {
        if (pendingUrl == null) return;
        String url = pendingUrl;
        pendingUrl = null;
        Task.executeSerial(() -> {
            if (!Setting.isIncognito()) cache.write(url);
        });
    }

    boolean invalidatePlayback() {
        pendingUrl = null;
        if (cache != null) Task.executeSerial(cache::remove);
        return cached;
    }

    VodPlayRequest freshAttempt() {
        VodPlayRequest fresh = new VodPlayRequest(key, flag, id, replay);
        fresh.bypassCache = true;
        return fresh;
    }

    public boolean allowsReadAhead(Site site) {
        if (site == null || site.isEmpty() || !key.equals(site.getKey()) || !site.getClick().isEmpty()) return false;
        boolean netdisk = SourcePolicy.netdiskSource(site.getName(), key, site.getApi())
                || SourcePolicy.netdiskLine(flag);
        if (!PlaybackPreset.directMedia(site.getType(), site.getApi(), site.getPlayUrl(), id, netdisk)) return false;
        try {
            return Sniffer.isVideoFormat(id, key);
        } catch (PatternSyntaxException invalidRule) {
            // A bad remote rule must not interrupt the current episode on the playback thread.
            return false;
        }
    }

    /** Build directly from a CMS URL. Do not invoke a plugin, extractor or drive API speculatively. */
    public Result readAheadResult(Site site) {
        if (!allowsReadAhead(site)) return Result.empty();
        Result result = new Result();
        result.setKey(key);
        result.setFlag(flag);
        result.setHeader(site.getHeader());
        result.setUrl(id);
        result.setParse(0);
        SearchSources.context(key).bindPlayback(result, site);
        return result;
    }

    public String getFlag() {
        return flag;
    }

    public String getKey() {
        return key;
    }

    public String getId() {
        return id;
    }

    public boolean matches(String key, Flag flag, Episode episode) {
        return TextUtils.equals(this.key, key) && flag != null && episode != null && TextUtils.equals(this.flag, flag.getFlag()) && TextUtils.equals(this.id, episode.getUrl());
    }

    public boolean matches(VodPlayRequest request) {
        return request != null && TextUtils.equals(key, request.key) && TextUtils.equals(flag, request.flag) && TextUtils.equals(id, request.id);
    }

    public boolean accepts(Result result) {
        return result != null && (result.getFlag().isEmpty() || TextUtils.equals(flag, result.getFlag()));
    }
}
