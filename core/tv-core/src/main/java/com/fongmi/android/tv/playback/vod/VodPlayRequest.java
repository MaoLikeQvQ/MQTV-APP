package com.fongmi.android.tv.playback.vod;

import android.text.TextUtils;

import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.player.PlaybackPreset;
import com.fongmi.android.tv.utils.Sniffer;

import java.util.regex.PatternSyntaxException;

public final class VodPlayRequest {

    private final String flag;
    private final String key;
    private final String id;
    private final boolean replay;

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
