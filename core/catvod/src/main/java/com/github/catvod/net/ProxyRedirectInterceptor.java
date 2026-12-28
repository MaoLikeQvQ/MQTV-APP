package com.github.catvod.net;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.net.ProtocolException;

import okhttp3.HttpUrl;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

final class ProxyRedirectInterceptor implements Interceptor {

    private final OkProxySelector selector;
    private final boolean repository;

    ProxyRedirectInterceptor(OkProxySelector selector) {
        this(selector, false);
    }

    ProxyRedirectInterceptor(OkProxySelector selector, boolean repository) {
        this.selector = selector;
        this.repository = repository;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request request = chain.request();
        if (repository) request = request.newBuilder().removeHeader("Proxy-Authorization").build();
        OkProxySelector.Policy previousPolicy = null;
        Response previousResponse = null;
        int followUpCount = 0;
        while (true) {
            OkProxySelector.Policy policy = null;
            Chain routed = chain;
            if (chain.getProxy() == null && chain.getProxySelector() == selector) {
                policy = selector.policy(request.url(), previousPolicy);
                // Java SOCKS password negotiation uses a process-wide Authenticator. Never
                // install credentials globally or silently retry an authenticated rule directly.
                if (repository && policy.rule() != null && policy.rule().getUrls().stream()
                        .anyMatch(url -> url.regionMatches(true, 0, "socks", 0, 5) && url.contains("@")))
                    throw new IOException("当前仓不支持需要账号密码的 SOCKS 代理");
                if (previousPolicy != null && !policy.sharesProxyCredentials(previousPolicy)) request = request.newBuilder().removeHeader("Proxy-Authorization").build();
                request = request.newBuilder().tag(OkProxySelector.Policy.class, policy).build();
                routed = chain.withProxySelector(policy);
            }
            Response response = routed.proceed(request);
            for (Response prior = response.priorResponse(); prior != null; prior = prior.priorResponse()) followUpCount++;
            response = withPriorResponse(response, previousResponse);
            if (followUpCount > 20) {
                response.close();
                throw new ProtocolException("Too many follow-up requests: " + followUpCount);
            }
            Request followUp = redirect(response, chain.getFollowSslRedirects());
            if (followUp == null) return response;
            RequestBody body = followUp.body();
            if (body != null && body.isOneShot()) return response;
            response.close();
            if (++followUpCount > 20) throw new ProtocolException("Too many follow-up requests: " + followUpCount);
            previousResponse = response.newBuilder().body(ResponseBody.EMPTY).build();
            previousPolicy = policy;
            request = followUp;
        }
    }

    private Response withPriorResponse(Response response, Response previous) {
        if (previous == null) return response;
        Response prior = response.priorResponse();
        return response.newBuilder().priorResponse(prior == null ? previous : withPriorResponse(prior, previous)).build();
    }

    private Request redirect(Response response, boolean followSslRedirects) {
        int code = response.code();
        if (code != 300 && code != 301 && code != 302 && code != 303 && code != 307 && code != 308) return null;
        String location = response.header("Location");
        if (location == null) return null;
        HttpUrl source = response.request().url();
        HttpUrl target = source.resolve(location);
        if (target == null || !source.scheme().equals(target.scheme()) && !followSslRedirects) return null;
        boolean crossOrigin = !OkHttp.sameOrigin(source, target);
        Request.Builder builder = repository && crossOrigin
                ? OkHttp.portableHeaders(response.request()) : response.request().newBuilder();
        String method = response.request().method();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            if (redirectsToGet(method, code)) {
                builder.method("GET", null).removeHeader("Transfer-Encoding").removeHeader("Content-Length").removeHeader("Content-Type");
            } else {
                builder.method(method, response.request().body());
            }
        }
        LiveNetwork live = response.request().tag(LiveNetwork.class);
        if (crossOrigin || live != null && LiveNetwork.hasCredentials(target)) builder.removeHeader("Authorization");
        Request redirected = builder.url(target).build();
        return live == null ? redirected : live.prepare(redirected);
    }

    private boolean redirectsToGet(String method, int code) {
        if (code == 303) return !"PROPFIND".equals(method);
        if (code == 307 || code == 308) return false;
        return !"PROPFIND".equals(method) && !"QUERY".equals(method);
    }
}
