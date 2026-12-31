package com.fongmi.android.tv.api.config.feed;

import com.fongmi.android.tv.api.Decoder;
import com.fongmi.tv.core.feed.ResourceFeed;
import com.github.catvod.net.OkHttp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.BufferedSource;

/** Feed requests must not inherit a site's auth-query interceptor, host overrides or proxies. */
public final class FeedHttp implements ResourceFeed.Fetcher {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .dispatcher(OkHttp.client().dispatcher())
            .callTimeout(30, TimeUnit.SECONDS)
            .build();
    private final String tag;
    private volatile Call active;
    private volatile boolean cancelled;

    public FeedHttp(String tag) {
        this.tag = tag;
    }

    // ResourceFeed visits a warehouse and its children sequentially with this same fetcher.
    public void cancel() {
        cancelled = true;
        Call call = active;
        if (call != null) call.cancel();
    }

    @Override
    public ResourceFeed.Response get(String url, String etag, int remaining) throws Exception {
        Request.Builder request = new Request.Builder().url(url).tag(tag);
        if (!etag.isEmpty()) request.header("If-None-Match", etag);
        Call call = CLIENT.newCall(request.build());
        active = call;
        if (cancelled) call.cancel();
        try (Response response = call.execute()) {
            String base = response.request().url().toString();
            if (response.code() == 304) return new ResourceFeed.Response(base, etag, null, 0);
            if (!response.isSuccessful()) throw new IllegalArgumentException("订阅请求失败 HTTP " + response.code());
            BufferedSource source = response.body().source();
            if (response.body().contentLength() > remaining || source.request(remaining + 1L)) {
                throw new ResourceFeed.LimitExceededException("订阅内容过大");
            }
            byte[] bytes = source.readByteArray();
            String data = Decoder.decode(new String(bytes, StandardCharsets.UTF_8));
            return new ResourceFeed.Response(base, response.header("ETag", ""), data, bytes.length);
        } catch (IOException error) {
            if (cancelled || Thread.currentThread().isInterrupted() || "Canceled".equals(error.getMessage())) throw new InterruptedException();
            throw new IOException("订阅网络请求失败，请检查网络或地址");
        } finally {
            active = null;
        }
    }
}
