package com.github.catvod.net.interceptor;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Managed sessions use system TLS verification, independent of the legacy plugin TLS client. */
public final class QuarkTransportInterceptor implements Interceptor {
    private static final class SecureClient {
        static final OkHttpClient INSTANCE = new OkHttpClient.Builder()
                .followRedirects(true).followSslRedirects(true)
                .addNetworkInterceptor(new QuarkAuthInterceptor()).build();
    }

    private final OkHttpClient client;

    public QuarkTransportInterceptor() { this(SecureClient.INSTANCE); }

    QuarkTransportInterceptor(OkHttpClient client) { this.client = client; }

    @Override public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        if (QuarkAuthInterceptor.enabled() && QuarkAuthInterceptor.accepts(request.url().scheme(), request.url().host())) {
            OkHttpClient scoped = client.newBuilder()
                    .connectTimeout(chain.connectTimeoutMillis(), TimeUnit.MILLISECONDS)
                    .readTimeout(chain.readTimeoutMillis(), TimeUnit.MILLISECONDS)
                    .writeTimeout(chain.writeTimeoutMillis(), TimeUnit.MILLISECONDS).build();
            return await(scoped.newCall(request), chain.call());
        }
        return chain.proceed(request);
    }

    static Response await(Call child, Call parent) throws IOException {
        Pending result = new Pending();
        try {
            if (parent.isCanceled() || Thread.currentThread().isInterrupted())
                throw new InterruptedIOException("夸克请求已取消");
            child.enqueue(result);
            while (!result.done.await(100, TimeUnit.MILLISECONDS)) {
                if (parent.isCanceled() || Thread.currentThread().isInterrupted())
                    throw new InterruptedIOException("夸克请求已取消");
            }
            if (parent.isCanceled() || Thread.currentThread().isInterrupted())
                throw new InterruptedIOException("夸克请求已取消");
            return result.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("夸克请求已中断");
        } finally {
            // A callback may race cancellation or arrive after this method has thrown.
            result.abandon();
            if (!result.delivered) child.cancel();
        }
    }

    private static final class Pending implements Callback {
        final CountDownLatch done = new CountDownLatch(1);
        private Response response;
        private IOException failure;
        private boolean abandoned;
        boolean delivered;

        @Override public synchronized void onFailure(Call call, IOException error) {
            failure = error;
            done.countDown();
        }

        @Override public synchronized void onResponse(Call call, Response value) {
            if (abandoned) value.close();
            else response = value;
            done.countDown();
        }

        synchronized Response take() throws IOException {
            if (failure != null) throw failure;
            if (response == null) throw new IOException("夸克请求没有返回响应");
            delivered = true;
            Response value = response;
            response = null;
            return value;
        }

        synchronized void abandon() {
            abandoned = true;
            if (response != null) { response.close(); response = null; }
        }
    }
}
