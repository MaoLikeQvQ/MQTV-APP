package com.fongmi.android.tv.search;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.api.config.VodConfig;
import com.github.catvod.utils.Trans;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;

/** CMS searches request full metadata once and expose their transport for timeout/cancel. */
public final class MobileSearchTask implements Callable<Result>, SearchCoordinator.Cancellable {

    private final Site site;
    private final String keyword;
    private final String page;
    private volatile Call call;
    private volatile boolean canceled;

    public MobileSearchTask(Site site, String keyword) {
        this(site, keyword, "1");
    }

    public MobileSearchTask(Site site, String keyword, String page) {
        this.page = page;
        this.site = site;
        this.keyword = Trans.t2s(keyword);
    }

    @Override
    public Result call() throws Exception {
        if (canceled || Thread.currentThread().isInterrupted()) throw new InterruptedException("Search canceled");
        if (site.getType() != 0 && site.getType() != 1) return SiteApi.searchContent(site, keyword, false, page);
        HttpUrl base = HttpUrl.parse(site.getApi());
        if (base == null) throw new IOException("Invalid source URL");
        HttpUrl.Builder url = base.newBuilder().setQueryParameter("ac", site.getType() == 0 ? "videolist" : "detail")
                .setQueryParameter("wd", keyword).setQueryParameter("pg", page);
        if (!site.getExt().isEmpty()) url.setQueryParameter("extend", site.getExt());
        Request.Builder request = new Request.Builder().url(url.build());
        site.getHeader().forEach(request::header);
        call = VodConfig.ownerOf(site).httpClient().newCall(request.build());
        call.timeout().timeout(15, TimeUnit.SECONDS);
        if (canceled) call.cancel();
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            if (response.body() == null) throw new IOException("Empty response");
            String body = response.body().string();
            if (site.getType() == 1) {
                var json = JsonParser.parseString(body);
                if (!json.isJsonObject() || !json.getAsJsonObject().has("list") || !json.getAsJsonObject().get("list").isJsonArray()) {
                    throw new IOException("Not a CMS result list");
                }
            }
            Result result = SiteApi.filterSearchResult(site, SiteApi.parseResult(site.getType(), response.request().url(), body));
            for (Vod vod : result.getList()) vod.setSite(site);
            return result;
        }
    }

    @Override
    public void cancel() {
        canceled = true;
        Call current = call;
        if (current != null) current.cancel();
    }
}
