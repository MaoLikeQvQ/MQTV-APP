package com.github.catvod.net.interceptor;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** UC credentials travel only through a client using system TLS verification. */
public final class UcTransportInterceptor implements Interceptor {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followRedirects(true).followSslRedirects(true)
            .addNetworkInterceptor(new UcAuthInterceptor()).build();

    @Override public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        if (UcAuthInterceptor.enabled() && UcAuthInterceptor.accepts(request.url().scheme(), request.url().host())) {
            OkHttpClient scoped = CLIENT.newBuilder()
                    .connectTimeout(chain.connectTimeoutMillis(), TimeUnit.MILLISECONDS)
                    .readTimeout(chain.readTimeoutMillis(), TimeUnit.MILLISECONDS)
                    .writeTimeout(chain.writeTimeoutMillis(), TimeUnit.MILLISECONDS).build();
            return QuarkTransportInterceptor.await(scoped.newCall(request), chain.call());
        }
        return chain.proceed(request);
    }
}
