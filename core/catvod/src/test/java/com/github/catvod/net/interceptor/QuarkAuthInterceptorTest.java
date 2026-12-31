package com.github.catvod.net.interceptor;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.Interceptor;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static org.junit.Assert.*;

public class QuarkAuthInterceptorTest {
    @After public void clear() { QuarkAuthInterceptor.setProvider(null); }

    @Test public void onlyExactHttpsQuarkHostsReceiveCredentials() throws Exception {
        AtomicInteger claims = new AtomicInteger();
        QuarkAuthInterceptor.setProvider(new QuarkAuthInterceptor.Provider() {
            public String cookie() { claims.incrementAndGet(); return "test-only=session"; }
            public void invalid(String cookie) { fail("not an auth failure"); }
        });
        for (String host : new String[]{"pan.quark.cn", "drive-pc.quark.cn", "drive-social-api.quark.cn"}) {
            assertEquals("test-only=session", run("https://" + host + "/account/info", 200).header("Cookie"));
        }
        for (String url : new String[]{"http://pan.quark.cn/account/info", "https://pan.quark.cn.evil.test/", "https://evil.test/", "https://uop.quark.cn/"}) {
            assertNull(run(url, 200).header("Cookie"));
        }
        assertEquals(3, claims.get());
    }

    @Test public void onlyExplicitUnauthorizedInvalidatesAndDoesNotReplay() throws Exception {
        AtomicInteger invalid = new AtomicInteger();
        AtomicInteger claims = new AtomicInteger();
        QuarkAuthInterceptor.setProvider(new QuarkAuthInterceptor.Provider() {
            public String cookie() { claims.incrementAndGet(); return "test-only=session"; }
            public void invalid(String cookie) { assertEquals("test-only=session", cookie); invalid.incrementAndGet(); }
        });
        for (int code : new int[]{200, 403, 404, 429, 500, 401}) run("https://drive-pc.quark.cn/1/clouddrive/file", code);
        assertEquals(1, invalid.get());
        assertEquals(6, claims.get());
    }

    @Test public void disabledProviderPreservesPluginCookie() throws Exception {
        assertEquals("plugin=own", run("https://pan.quark.cn/", 200, "plugin=own").header("Cookie"));
    }

    @Test public void redirectCannotCarryManagedCookieToAnotherOrigin() throws Exception {
        QuarkAuthInterceptor.setProvider(new QuarkAuthInterceptor.Provider() {
            public String cookie() { return "test-only=session"; }
            public void invalid(String cookie) { }
        });
        Request source = run("https://pan.quark.cn/", 302);
        assertEquals("test-only=session", source.header("Cookie"));
        assertNull(run(source.newBuilder().url("https://evil.test/").build(), 200).header("Cookie"));
        assertNull(run(source.newBuilder().url("http://pan.quark.cn/").build(), 200).header("Cookie"));
    }

    private Request run(String url, int code) throws Exception { return run(url, code, null); }

    private Request run(String url, int code, String cookie) throws Exception {
        Request.Builder builder = new Request.Builder().url(url);
        if (cookie != null) builder.header("Cookie", cookie);
        return run(builder.build(), code);
    }

    private Request run(Request original, int code) throws Exception {
        AtomicReference<Request> sent = new AtomicReference<>();
        AtomicInteger proceeds = new AtomicInteger();
        Interceptor.Chain chain = (Interceptor.Chain) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Interceptor.Chain.class}, (proxy, method, args) -> {
            if (method.getName().equals("request")) return original;
            if (method.getName().equals("proceed")) {
                proceeds.incrementAndGet();
                sent.set((Request) args[0]);
                return new Response.Builder().request(sent.get()).protocol(Protocol.HTTP_1_1).code(code).message("test")
                        .body(ResponseBody.create(null, new byte[0])).build();
            }
            throw new AssertionError(method.getName());
        });
        try (Response ignored = new QuarkAuthInterceptor().intercept(chain)) { assertEquals(1, proceeds.get()); }
        return sent.get();
    }
}
