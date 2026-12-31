package com.fongmi.android.tv.player.extractor;

import android.net.Uri;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.bean.Core;
import com.fongmi.android.tv.exception.ExtractException;
import com.fongmi.android.tv.setting.LiveSetting;
import com.fongmi.android.tv.utils.Download;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.hook.Hook;
import com.fongmi.tv.core.R;
import com.github.catvod.utils.Path;
import com.tvbus.engine.Listener;
import com.tvbus.engine.TVCore;

import java.io.File;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeoutException;

public class TVBus implements Source.Extractor {

    private final Object libraryLock = new Object();
    private volatile Configuration configuration;
    private volatile Core loadedCore;
    private Session session;

    @Override
    public boolean match(Uri uri) {
        return "tvbus".equals(UrlUtil.scheme(uri));
    }

    @Override
    public String fetch(String url) throws Exception {
        Session current = begin();
        boolean resolved = false;
        try {
            Configuration prepared = prepare(current, LiveConfig.get().getHome().getCore());
            start(current, prepared, url);
            String hls = current.awaitUrl();
            check(current);
            if (hls.isEmpty()) throw new ExtractException(ResUtil.getString(R.string.error_play_url));
            if (hls.startsWith("-")) throw new ExtractException(ResUtil.getString(R.string.error_play_tvbus, hls));
            resolved = true;
            return hls;
        } catch (CancellationException e) {
            throw e;
        } catch (TimeoutException e) {
            throw new ExtractException(ResUtil.getString(R.string.error_play_timeout));
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            ExtractException error = new ExtractException(ResUtil.getString(R.string.error_play_url));
            error.initCause(e);
            throw error;
        } finally {
            if (!resolved) close(current);
        }
    }

    private synchronized Session begin() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        stop();
        return session = new Session();
    }

    private Configuration prepare(Session current, Core core) throws Exception {
        Configuration cached = configuration;
        // Core.equals compares only the native signature, not the subscription's credentials.
        if (cached != null && cached.core() == core) return cached;
        Core loaded = loadedCore;
        if (loaded != null && !loaded.equals(core)) change(current);
        String path;
        // A cancelled download may still own the target file. Do not hold the session lock during I/O.
        synchronized (libraryLock) {
            check(current);
            String url = core.getSo();
            File so = new File(Path.so(), UrlUtil.path(url));
            if (!Path.exists(so)) Download.create(url, so).get();
            path = so.getAbsolutePath();
        }
        check(current);
        return new Configuration(core, path, core.getHook(), core.getAuth(), core.getName(), core.getPass(), core.getDomain());
    }

    private synchronized void start(Session current, Configuration prepared, String url) throws TimeoutException {
        check(current);
        try {
            App.get().setHook(prepared.hook());
            current.init(prepared);
        } finally {
            App.get().setHook(null);
        }
        loadedCore = prepared.core();
        check(current);
        configuration = prepared;
        current.engine.start(url);
    }

    private synchronized void check(Session current) throws TimeoutException {
        if (session != current || Thread.currentThread().isInterrupted()) throw new CancellationException();
        current.checkDeadline();
    }

    private synchronized void change(Session current) throws ExtractException, TimeoutException {
        check(current);
        LiveSetting.putBoot(true);
        App.post(() -> System.exit(0), 100);
        throw new ExtractException(ResUtil.getString(R.string.error_play_url));
    }

    private synchronized void close(Session current) {
        if (session == current) stop();
    }

    @Override
    public synchronized void stop() {
        Session previous = session;
        session = null;
        if (previous != null) previous.close();
    }

    @Override
    public synchronized void exit() {
        configuration = null;
        stop();
    }

    private record Configuration(Core core, String library, Hook hook, String auth, String name, String pass, String domain) {}

    // The native callbacks have no channel id. Never reuse a listener for another start.
    private static final class Session extends TVBusRequest implements Listener {
        private TVCore engine;

        Session() {
            super(Constant.TIMEOUT_PARSE_LIVE);
        }

        void init(Configuration config) {
            Core core = config.core();
            engine = new TVCore(config.library());
            engine.listener(this).auth(config.auth()).name(config.name()).pass(config.pass())
                    .domain(config.domain()).broker(core.getBroker());
            for (Core.Option option : core.getOption()) engine.option(option.getKey(), option.getValues());
            engine.serv(0).play(8902).mode(1).init();
        }

        void close() {
            cancel();
            if (engine == null) return;
            engine.stop();
            engine.quit();
        }

        @Override public void onInited(String result) {}
        @Override public void onStart(String result) {}
        @Override public void onInfo(String result) {}
    }
}
