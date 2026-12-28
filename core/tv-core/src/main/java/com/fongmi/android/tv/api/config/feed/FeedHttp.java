package com.fongmi.android.tv.api.config.feed;

import com.fongmi.android.tv.api.Decoder;
import com.fongmi.tv.core.feed.ResourceFeed;
import com.github.catvod.net.OkHttp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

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

    public FeedHttp(String tag) {
        this.tag = tag;
    }

    @Override
    public ResourceFeed.Response get(String url, String etag, int remaining) throws Exception {
        Request.Builder request = new Request.Builder().url(url).tag(tag);
        if (!etag.isEmpty()) request.header("If-None-Match", etag);
        try (Response response = CLIENT.newCall(request.build()).execute()) {
            String base = response.request().url().toString();
            if (response.code() == 304) return new ResourceFeed.Response(base, etag, null, 0);
            if (!response.isSuccessful()) throw new IllegalArgumentException("订阅请求失败 HTTP " + response.code());
            BufferedSource source = response.body().source();
            if (response.body().contentLength() > remaining || source.request(remaining + 1L)) {
                throw new IllegalArgumentException("订阅内容过大");
            }
            byte[] bytes = source.readByteArray();
            String data = Decoder.decode(new String(bytes, StandardCharsets.UTF_8));
            return new ResourceFeed.Response(base, response.header("ETag", ""), data, bytes.length);
        } catch (IOException error) {
            if (Thread.currentThread().isInterrupted() || "Canceled".equals(error.getMessage())) throw new InterruptedException();
            throw new IOException("订阅网络请求失败，请检查网络或地址");
        }
    }
}
