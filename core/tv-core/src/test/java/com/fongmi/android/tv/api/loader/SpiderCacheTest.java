package com.fongmi.android.tv.api.loader;

import android.content.Context;

import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

public class SpiderCacheTest {

    @Test
    public void unusedLoadersDoNotStartNativeRuntimesForProxyOrCleanup() throws Exception {
        JsLoader js = new JsLoader(jar -> { throw new AssertionError("Unexpected JAR load"); });
        PyLoader py = new PyLoader();
        js.setRecent("unused");
        py.setRecent("unused");
        assertNull(js.proxy(Map.of()));
        assertNull(py.proxy(Map.of()));
        js.clear();
        py.clear();
        assertTrue(js.getSpider("unused", "a.js", "", "") instanceof SpiderNull);
        assertTrue(py.getSpider("unused", "a.py", "") instanceof SpiderNull);
    }

    @Test
    public void failuresAreRetryableAndOnlySuccessfulSpidersArePublished() {
        SpiderCache cache = new SpiderCache(() -> null);
        AtomicInteger destroyed = new AtomicInteger();
        Spider broken = new Spider() {
            @Override public void init(Context context, String extend) throws Exception {
                throw new Exception("temporary failure");
            }
            @Override public void destroy() { destroyed.incrementAndGet(); }
        };
        assertTrue(cache.load("id", "site", "", () -> null) instanceof SpiderNull);
        assertTrue(cache.load("id", "site", "", SpiderNull::new) instanceof SpiderNull);
        assertTrue(cache.load("id", "site", "", () -> broken) instanceof SpiderNull);
        assertEquals(1, destroyed.get());
        assertNull(cache.find("id"));

        Spider ok = new Spider() {
            @Override public void init(Context context, String extend) {
                assertEquals("site", siteKey);
                assertEquals("config", extend);
            }
            @Override public void destroy() { destroyed.incrementAndGet(); }
        };
        assertSame(ok, cache.load("id", "site", "config", () -> ok));
        assertSame(ok, cache.load("id", "site", "config", () -> broken));
        assertSame(ok, cache.find("id"));
        cache.clear();
        cache.clear();
        assertEquals(2, destroyed.get());
    }

    @Test
    public void incompatiblePluginErrorReachesCallerAndDoesNotPoisonNextAttempt() throws Exception {
        SpiderCache cache = new SpiderCache(() -> null);
        Constructor<JarLoader.IncompatiblePluginException> constructor =
                JarLoader.IncompatiblePluginException.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        var blocked = constructor.newInstance();
        assertSame(blocked, assertThrows(JarLoader.IncompatiblePluginException.class,
                () -> cache.load("id", "site", "", () -> { throw blocked; })));
        Spider ok = new Spider() {};
        assertSame(ok, cache.load("id", "site", "", () -> ok));
    }

    @Test(timeout = 10000)
    public void concurrentCallersShareOneInitializationWhileOtherSitesProceed() throws Exception {
        SpiderCache cache = new SpiderCache(() -> null);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger attempts = new AtomicInteger();
        Spider spider = new Spider() {
            @Override public void init(Context context, String extend) throws Exception {
                started.countDown();
                release.await();
            }
        };
        Callable<Spider> load = () -> cache.load("id", "site", "", () -> {
            attempts.incrementAndGet();
            return spider;
        });
        try {
            Future<Spider> first = pool.submit(load);
            assertTrue(started.await(3, SECONDS));
            assertNull(cache.find("id"));
            Future<Spider> second = pool.submit(load);
            Future<Boolean> interrupted = pool.submit(() -> {
                Thread.currentThread().interrupt();
                return load.call() instanceof SpiderNull && Thread.currentThread().isInterrupted();
            });
            assertTrue(interrupted.get(3, SECONDS));
            Spider other = new Spider() {};
            assertSame(other, cache.load("other", "other", "", () -> other));
            release.countDown();
            assertSame(spider, first.get(3, SECONDS));
            assertSame(spider, second.get(3, SECONDS));
            assertEquals(1, attempts.get());
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test(timeout = 5000)
    public void reentrantInitializationDoesNotWaitOnItself() {
        SpiderCache cache = new SpiderCache(() -> null);
        Spider ok = new Spider() {};
        Spider loaded = cache.load("id", "site", "", () -> {
            assertTrue(cache.load("id", "site", "", () -> ok) instanceof SpiderNull);
            return ok;
        });
        assertSame(ok, loaded);
    }

    @Test(timeout = 10000)
    public void oldCleanupAndLateCompletionCannotAffectNewSubscription() throws Exception {
        SpiderCache old = new SpiderCache(() -> null);
        SpiderCache current = new SpiderCache(() -> null);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger destroyed = new AtomicInteger();
        Spider slow = new Spider() {
            @Override public void init(Context context, String extend) throws Exception {
                started.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    cancelled.countDown();
                    release.await();
                }
            }
            @Override public void destroy() { destroyed.incrementAndGet(); }
        };
        try {
            Future<Spider> pending = pool.submit(() -> old.load("id", "site", "", () -> slow));
            assertTrue(started.await(3, SECONDS));
            old.retire();
            assertTrue(cancelled.await(3, SECONDS));
            Spider ok = new Spider() {};
            assertSame(ok, current.load("id", "site", "", () -> ok));
            old.clear();
            release.countDown();
            assertTrue(pending.get(3, SECONDS) instanceof SpiderNull);
            assertNull(old.find("id"));
            assertEquals(1, destroyed.get());
            assertSame(ok, current.find("id"));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
