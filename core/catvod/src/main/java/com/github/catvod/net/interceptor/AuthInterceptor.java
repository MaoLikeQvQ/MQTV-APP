package com.github.catvod.net.interceptor;

import androidx.annotation.NonNull;

import com.github.catvod.net.LiveNetwork;
import com.github.catvod.utils.Auth;
import com.google.common.net.HttpHeaders;

import java.io.IOException;
import java.net.URI;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

public class AuthInterceptor implements Interceptor {

    private final ConcurrentHashMap<String, String> userMap;

    public AuthInterceptor() {
        userMap = new ConcurrentHashMap<>();
    }

    public void clear() {
        userMap.clear();
    }

    @NonNull
    @Override
    public Response intercept(Chain chain) throws IOException {
        LiveNetwork live = chain.request().tag(LiveNetwork.class);
        if (live != null) return live(chain, live);
        Request request = check(chain.request());
        Response response = chain.proceed(request);
        if (response.code() != 401) return response;
        String host = request.url().host();
        String user = request.url().uri().getUserInfo();
        if (user == null) user = userMap.get(host);
        if (user == null) return response;
        response.close();
        String header = response.header(HttpHeaders.WWW_AUTHENTICATE);
        String auth = digest(header) ? Auth.digest(user, header, request) : Auth.basic(user);
        return chain.proceed(request.newBuilder().header(HttpHeaders.AUTHORIZATION, auth).build());
    }

    private Response live(Chain chain, LiveNetwork live) throws IOException {
        Request request = chain.request();
        if (request.header(HttpHeaders.AUTHORIZATION) != null) return chain.proceed(request);
        String user = request.url().uri().getUserInfo();
        if (user == null) user = live.credentials(request);
        if (user == null) return chain.proceed(request);
        Response response = chain.proceed(request.newBuilder().header(HttpHeaders.AUTHORIZATION, Auth.basic(user)).build());
        Request challenged = response.request();
        String header = response.header(HttpHeaders.WWW_AUTHENTICATE);
        if (response.code() != 401 || !digest(header) || !request.url().scheme().equals(challenged.url().scheme())
                || !request.url().host().equals(challenged.url().host()) || request.url().port() != challenged.url().port()
                || !Auth.basic(user).equals(challenged.header(HttpHeaders.AUTHORIZATION))) return response;
        response.close();
        return chain.proceed(challenged.newBuilder()
                .header(HttpHeaders.AUTHORIZATION, Auth.digest(user, header, challenged)).build());
    }

    private boolean digest(String header) {
        return header != null && header.startsWith("Digest");
    }

    private Request check(Request request) {
        URI uri = request.url().uri();
        if (uri.getUserInfo() == null) return request;
        userMap.put(request.url().host(), uri.getUserInfo());
        return request.newBuilder().header(HttpHeaders.AUTHORIZATION, Auth.basic(uri.getUserInfo())).build();
    }
}
