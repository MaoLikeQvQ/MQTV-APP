package com.github.catvod.net;

import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Immutable routing and credentials for one live playlist. Never serialize or publish to a shared client. */
public final class LiveNetwork {

    private final OkHttpClient base;
    private final OkHttpClient client;
    private final boolean routed;
    private final HttpUrl origin;
    private final Map<String, String> headers;
    private final String token;
    private final String user;

    private LiveNetwork(OkHttpClient base, boolean routed, HttpUrl origin, Map<String, String> headers, String token, String user) {
        this.base = base;
        this.routed = routed;
        this.origin = origin;
        this.headers = headers;
        this.token = token;
        this.user = user;
        OkHttpClient.Builder builder = base.newBuilder();
        builder.interceptors().add(0, chain -> chain.proceed(prepare(chain.request())));
        this.client = builder.build();
    }

    private static final class Default {
        static final LiveNetwork INSTANCE = new LiveNetwork(OkHttp.repository(List.of(), List.of(), List.of()), false, null, Map.of(), null, null);
    }

    public static LiveNetwork direct() {
        return Default.INSTANCE;
    }

    public static LiveNetwork create(List<Header> headers, List<Proxy> proxies, List<String> hosts) {
        if (headers.isEmpty() && proxies.isEmpty() && hosts.isEmpty()) return direct();
        return new LiveNetwork(OkHttp.repository(headers, proxies, hosts), true, null, Map.of(), null, null);
    }

    public OkHttpClient client() {
        return client;
    }

    public LiveNetwork withoutCredentials() {
        if (origin == null) return this;
        return new LiveNetwork(base, routed, null, Map.of(), null, null);
    }

    /** Only credentials supplied to and accepted by the actual playlist origin may be inherited. */
    public LiveNetwork capture(Request source, Response response) {
        Request accepted = response.request();
        HttpUrl url = source.url();
        if (!response.isSuccessful() || !OkHttp.sameOrigin(url, accepted.url())) return withoutCredentials();
        Map<String, String> inherited = new HashMap<>();
        for (String name : source.headers().names()) {
            String value = source.header(name);
            if (!"Proxy-Authorization".equalsIgnoreCase(name) && !RepositoryHeaders.portable(name, value)
                    && value != null && value.equals(accepted.header(name))) inherited.put(name, value);
        }
        String user = null;
        String token = null;
        if (source.header("Authorization") == null) {
            user = url.uri().getUserInfo();
            if (user != null && accepted.header("Authorization") == null) user = null;
            String parameter = url.queryParameter("auth");
            if (user == null && parameter != null && !parameter.isEmpty()
                    && parameter.equals(accepted.url().queryParameter("auth"))) token = parameter;
        }
        if (inherited.isEmpty() && user == null && token == null) return withoutCredentials();
        return new LiveNetwork(base, routed, url, Map.copyOf(inherited), token, user);
    }

    /** A channel URL may explicitly override the playlist token for its own HLS/DASH children. */
    public LiveNetwork forChannel(String address) {
        HttpUrl url = HttpUrl.parse(address);
        if (url == null) return withoutCredentials();
        if (!hasCredentials(url)) return origin == null || OkHttp.sameOrigin(origin, url) ? this : withoutCredentials();
        String user = url.uri().getUserInfo();
        String token = user == null ? url.queryParameter("auth") : null;
        return new LiveNetwork(base, routed, url, Map.of(), token, user);
    }

    public boolean requiresScopedTransport() {
        return routed || origin != null;
    }

    static boolean hasCredentials(HttpUrl url) {
        return url.uri().getUserInfo() != null || url.queryParameterNames().contains("auth");
    }

    private boolean accepts(Request request) {
        return origin != null && OkHttp.sameOrigin(origin, request.url())
                && request.header("Authorization") == null && !hasCredentials(request.url());
    }

    public String credentials(Request request) {
        return user != null && accepts(request) ? user : null;
    }

    Request prepare(Request request) {
        Request.Builder builder = request.newBuilder().tag(LiveNetwork.class, this).removeHeader("Proxy-Authorization");
        if (accepts(request)) {
            if (token != null) builder.url(request.url().newBuilder().addQueryParameter("auth", token).build());
            headers.forEach((name, value) -> {
                if (request.header(name) == null) builder.header(name, value);
            });
        }
        return builder.build();
    }
}
