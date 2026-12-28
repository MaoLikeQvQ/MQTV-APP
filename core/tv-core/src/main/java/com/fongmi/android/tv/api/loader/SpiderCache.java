package com.fongmi.android.tv.api.loader;

import android.content.Context;

import com.fongmi.android.tv.App;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Supplier;
import java.util.logging.Logger;

/** One cache per loader generation. Plugin code never runs under the cache lock. */
final class SpiderCache {
    private final Supplier<Context> context;
    private final Map<String, Spider> ready = new HashMap<>();
    private final Map<String, Initialization> loading = new HashMap<>();
    private volatile boolean retired;

    SpiderCache() {
        this(() -> App.get());
    }

    SpiderCache(Supplier<Context> context) {
        this.context = context;
    }

    private static final class Initialization extends FutureTask<Spider> {
        final Thread owner = Thread.currentThread();

        Initialization(Callable<Spider> initializer) {
            super(initializer);
        }
    }

    Spider load(String key, String siteKey, String ext, Callable<Spider> factory) {
        Initialization task;
        synchronized (this) {
            if (retired) return new SpiderNull();
            Spider cached = ready.get(key);
            if (cached != null) return cached;
            task = loading.get(key);
            if (task == null) {
                task = new Initialization(() -> initialize(key, siteKey, ext, factory));
                loading.put(key, task);
            } else if (task.owner == Thread.currentThread()) {
                // A plugin may call back into the host during init. Never wait on itself.
                return new SpiderNull();
            }
        }
        try {
            // Use the caller's executor and its subscription-specific network context.
            if (task.owner == Thread.currentThread()) task.run();
            Spider spider = task.get();
            return retired || spider == null ? new SpiderNull() : spider;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new SpiderNull();
        } catch (CancellationException e) {
            return new SpiderNull();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof JarLoader.IncompatiblePluginException incompatible) throw incompatible;
            if (e.getCause() instanceof VirtualMachineError fatal) throw fatal;
            if (e.getCause() instanceof InterruptedException && task.owner == Thread.currentThread()) {
                Thread.currentThread().interrupt();
            }
            Logger.getLogger(SpiderCache.class.getName()).warning("Plugin initialization failed: " + e.getCause().getClass().getSimpleName());
            return new SpiderNull();
        } finally {
            synchronized (this) {
                if (task.isDone()) loading.remove(key, task);
            }
        }
    }

    private Spider initialize(String key, String siteKey, String ext, Callable<Spider> factory) throws Exception {
        Spider spider = factory.call();
        if (spider == null || spider instanceof SpiderNull) return null;
        boolean published = false;
        try {
            if (retired) return null;
            spider.siteKey = siteKey;
            spider.init(context.get(), ext);
            synchronized (this) {
                if (retired) return null;
                ready.put(key, spider);
                published = true;
                return spider;
            }
        } finally {
            // A slow initializer may finish after the subscription's cleanup task has run.
            if (!published) destroy(spider);
        }
    }

    synchronized Spider find(String key) {
        return retired || key == null ? null : ready.get(key);
    }

    boolean retired() {
        return retired;
    }

    synchronized void retire() {
        retired = true;
        for (Initialization task : loading.values()) task.cancel(task.owner != Thread.currentThread());
        loading.clear();
    }

    void clear() {
        Spider[] active;
        synchronized (this) {
            retire();
            active = ready.values().toArray(new Spider[0]);
            ready.clear();
        }
        for (Spider spider : active) destroy(spider);
    }

    private static void destroy(Spider spider) {
        boolean interrupted = Thread.interrupted();
        try {
            spider.destroy();
        } catch (Exception | LinkageError e) {
            // One broken plugin must not prevent the others from releasing their resources.
            e.printStackTrace();
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
