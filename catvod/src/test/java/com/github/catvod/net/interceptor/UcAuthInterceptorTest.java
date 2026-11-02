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

public class UcAuthInterceptorTest {
    @After public void clear() { UcAuthInterceptor.setProvider(null); }

    @Test public void onlyExactHttpsUcHostsReceiveCredentials() throws Exception {
        AtomicInteger claims = new AtomicInteger();
        UcAuthInterceptor.setProvider(new UcAuthInterceptor.Provider() {
            public String cookie() { claims.incrementAndGet(); return "test-only=session"; }
            public void invalid(String cookie) { fail("not an auth failure"); }
        });
        for (String host : new String[]{"drive.uc.cn", "pc-api.uc.cn"}) {
            assertEquals("test-only=session", run("https://" + host + "/account/info", 200).header("Cookie"));
        }
        for (String url : new String[]{"http://drive.uc.cn/account/info", "https://drive.uc.cn.evil.test/", "https://evil.test/", "https://passport.uc.cn/"}) {
            assertNull(run(url, 200).header("Cookie"));
        }
        assertEquals(2, claims.get());
    }

    @Test public void onlyExplicitUnauthorizedInvalidatesAndDoesNotReplay() throws Exception {
        AtomicInteger invalid = new AtomicInteger();
        AtomicInteger claims = new AtomicInteger();
        UcAuthInterceptor.setProvider(new UcAuthInterceptor.Provider() {
            public String cookie() { claims.incrementAndGet(); return "test-only=session"; }
            public void invalid(String cookie) { assertEquals("test-only=session", cookie); invalid.incrementAndGet(); }
        });
        for (int code : new int[]{200, 403, 404, 429, 500, 401}) run("https://pc-api.uc.cn/1/clouddrive/file", code);
        assertEquals(1, invalid.get());
        assertEquals(6, claims.get());
    }

    @Test public void disabledProviderPreservesPluginCookie() throws Exception {
        assertEquals("plugin=own", run("https://drive.uc.cn/", 200, "plugin=own").header("Cookie"));
    }

    @Test public void redirectCannotCarryManagedCookieToAnotherOrigin() throws Exception {
        UcAuthInterceptor.setProvider(new UcAuthInterceptor.Provider() {
            public String cookie() { return "test-only=session"; }
            public void invalid(String cookie) { }
        });
        Request source = run("https://drive.uc.cn/", 302);
        assertEquals("test-only=session", source.header("Cookie"));
        assertNull(run(source.newBuilder().url("https://evil.test/").build(), 200).header("Cookie"));
        assertNull(run(source.newBuilder().url("http://drive.uc.cn/").build(), 200).header("Cookie"));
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
        try (Response ignored = new UcAuthInterceptor().intercept(chain)) { assertEquals(1, proceeds.get()); }
        return sent.get();
    }
}
