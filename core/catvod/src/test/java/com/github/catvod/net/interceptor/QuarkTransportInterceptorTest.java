package com.github.catvod.net.interceptor;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;
import okio.Buffer;
import okio.Timeout;

import static org.junit.Assert.*;

public class QuarkTransportInterceptorTest {
    @After public void clear() { QuarkAuthInterceptor.setProvider(null); }

    @Test public void inheritsPerRequestTimeoutsWithoutNetworkAccess() throws Exception {
        QuarkAuthInterceptor.setProvider(new QuarkAuthInterceptor.Provider() {
            public String cookie() { return "fixture"; }
            public void invalid(String cookie) { }
        });
        Request request = new Request.Builder().url("https://pan.quark.cn/").build();
        FakeCall parent = new FakeCall();
        AtomicReference<int[]> timeouts = new AtomicReference<>();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            timeouts.set(new int[]{chain.connectTimeoutMillis(), chain.readTimeoutMillis(), chain.writeTimeoutMillis()});
            return response(chain.request(), new AtomicBoolean());
        }).build();
        Interceptor.Chain chain = (Interceptor.Chain) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Interceptor.Chain.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "request": return request;
                case "call": return parent.call;
                case "connectTimeoutMillis": return 1234;
                case "readTimeoutMillis": return 2345;
                case "writeTimeoutMillis": return 3456;
                default: throw new AssertionError(method.getName());
            }
        });
        try (Response result = new QuarkTransportInterceptor(client).intercept(chain)) { assertEquals(200, result.code()); }
        assertArrayEquals(new int[]{1234, 2345, 3456}, timeouts.get());
    }

    @Test public void parentCancellationCancelsChildAndClosesLateResponse() throws Exception {
        FakeCall child = new FakeCall(), parent = new FakeCall();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread waiter = waitFor(child, parent, failure);
        assertTrue(child.started.await(2, TimeUnit.SECONDS));
        parent.cancel();
        waiter.join(2000);
        assertFalse(waiter.isAlive());
        assertTrue(failure.get() instanceof InterruptedIOException);
        assertTrue(child.isCanceled());
        AtomicBoolean closed = new AtomicBoolean();
        child.callback.onResponse(child.call, response(child.request(), closed));
        assertTrue(closed.get());
    }

    @Test public void threadInterruptionCancelsChildAndPreservesInterruptFlag() throws Exception {
        FakeCall child = new FakeCall(), parent = new FakeCall();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread waiter = waitFor(child, parent, failure);
        assertTrue(child.started.await(2, TimeUnit.SECONDS));
        waiter.interrupt();
        waiter.join(2000);
        assertFalse(waiter.isAlive());
        assertTrue(failure.get() instanceof InterruptedIOException);
        assertTrue(waiter.isInterrupted());
        assertTrue(child.isCanceled());
    }

    @Test public void asynchronousFailureRemainsVisible() throws Exception {
        FakeCall child = new FakeCall(), parent = new FakeCall();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread waiter = waitFor(child, parent, failure);
        assertTrue(child.started.await(2, TimeUnit.SECONDS));
        IOException expected = new IOException("fixture failure");
        child.callback.onFailure(child.call, expected);
        waiter.join(2000);
        assertSame(expected, failure.get());
        assertTrue(child.isCanceled());
    }

    private Thread waitFor(FakeCall child, FakeCall parent, AtomicReference<Throwable> failure) {
        Thread waiter = new Thread(() -> {
            try (Response ignored = QuarkTransportInterceptor.await(child.call, parent.call)) { fail("must not complete successfully"); }
            catch (Throwable error) { failure.set(error); }
        });
        waiter.start();
        return waiter;
    }

    private static Response response(Request request, AtomicBoolean closed) {
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(new ResponseBody() {
                    private final Buffer buffer = new Buffer();
                    public MediaType contentType() { return null; }
                    public long contentLength() { return 0; }
                    public BufferedSource source() { return buffer; }
                    @Override public void close() { closed.set(true); super.close(); }
                }).build();
    }

    private static final class FakeCall {
        final CountDownLatch started = new CountDownLatch(1);
        volatile Callback callback;
        volatile boolean canceled;
        final Call call = (Call) Proxy.newProxyInstance(Call.class.getClassLoader(), new Class[]{Call.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "request": return request();
                case "execute": throw new AssertionError("must use asynchronous execution");
                case "enqueue": callback = (Callback) args[0]; started.countDown(); return null;
                case "cancel": cancel(); return null;
                case "isExecuted": return callback != null;
                case "isCanceled": return isCanceled();
                case "timeout": return new Timeout();
                default: throw new AssertionError(method.getName());
            }
        });
        Request request() { return new Request.Builder().url("https://pan.quark.cn/").build(); }
        void cancel() { canceled = true; }
        boolean isCanceled() { return canceled; }
    }
}
