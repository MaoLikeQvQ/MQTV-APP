package com.github.catvod.net.interceptor;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/** Adds the managed session only to Uc's account and drive APIs, including redirects. */
public final class UcAuthInterceptor implements Interceptor {
    public interface Provider {
        String cookie() throws IOException;
        void invalid(String cookie) throws IOException;
    }

    private static final class ManagedCookie { }
    private static volatile Provider provider;

    public static boolean enabled() { return provider != null; }

    public static void setProvider(Provider value) { provider = value; }

    public static boolean accepts(String scheme, String host) {
        return "https".equals(scheme) && ("drive.uc.cn".equals(host) || "pc-api.uc.cn".equals(host));
    }

    @Override public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        // The host's proxy redirect handler copies request headers and tags across origins.
        if (request.tag(ManagedCookie.class) != null)
            request = request.newBuilder().removeHeader("Cookie").tag(ManagedCookie.class, null).build();
        Provider current = provider;
        String cookie = current != null && accepts(request.url().scheme(), request.url().host()) ? current.cookie() : "";
        if (!cookie.isEmpty()) {
            request = request.newBuilder().header("Cookie", cookie).tag(ManagedCookie.class, new ManagedCookie()).build();
        }
        Response response = chain.proceed(request);
        // Never replay a transfer/write request. The next request may obtain another account.
        if (!cookie.isEmpty() && response.code() == 401) {
            try { current.invalid(cookie); }
            catch (IOException e) { response.close(); throw e; }
        }
        return response;
    }
}
