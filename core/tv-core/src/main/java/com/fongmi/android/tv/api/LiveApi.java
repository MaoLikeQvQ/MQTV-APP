package com.fongmi.android.tv.api;

import androidx.annotation.NonNull;

import com.fongmi.tv.core.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.loader.EpgLoader;
import com.fongmi.android.tv.api.parser.EpgParser;
import com.fongmi.android.tv.api.parser.LiveParser;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Epg;
import com.fongmi.android.tv.bean.EpgData;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.player.extractor.Source;
import com.github.catvod.net.LiveNetwork;
import com.github.catvod.net.OkHttp;
import com.github.catvod.net.RepositoryHeaders;

import java.time.ZoneId;

import okhttp3.HttpUrl;

public class LiveApi {

    public static void parse(@NonNull Live item) throws Exception {
        LiveParser.start(item.recent());
        item.getGroups().removeIf(Group::isEmpty);
        if (item.getGroups().isEmpty() || item.getGroups().get(0).isKeep()) return;
        item.getGroups().add(0, Group.create(R.string.keep));
        LiveConfig.get().applyKeepsToGroups(item.getGroups());
    }

    public static boolean parseXml(@NonNull Live item) {
        return item.getEpgXml().stream().map(url -> startXml(item, url)).reduce(false, Boolean::logicalOr);
    }

    @NonNull
    public static Epg getEpg(@NonNull Channel item, @NonNull ZoneId zoneId) {
        return new EpgLoader(item, zoneId).load();
    }

    @NonNull
    public static Result getUrl(@NonNull Channel item) throws Exception {
        return resolve(item, null);
    }

    @NonNull
    public static Result getUrl(@NonNull Channel item, @NonNull EpgData data) throws Exception {
        return resolve(item, data);
    }

    private static Result resolve(Channel item, EpgData data) throws Exception {
        Source.get().stop();
        Result result = item.result();
        LiveNetwork network = result.getLiveNetwork();
        String source = result.getRealUrl();
        try (OkHttp.Scope ignored = OkHttp.use(network.client())) {
            result.setUrl(Source.get().fetch(result));
        }
        if (data != null) result.setUrl(item.getCatchup().format(result.getRealUrl(), data));
        String target = result.getRealUrl();
        if (!source.equals(target)) {
            HttpUrl start = HttpUrl.parse(source);
            HttpUrl end = HttpUrl.parse(target);
            if (start == null || end == null || !OkHttp.sameOrigin(start, end)) {
                result.getHeader().entrySet().removeIf(e -> !RepositoryHeaders.portable(e.getKey(), e.getValue()));
            }
            result.setLiveNetwork(network.forChannel(target));
        }
        if (data != null && item.isRtsp()) result.getHeader().put("rtsp_range", data.getRange());
        return result;
    }

    private static boolean startXml(Live item, String url) {
        try {
            EpgParser.start(item, url);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }
}
