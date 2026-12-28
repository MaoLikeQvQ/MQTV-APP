package com.fongmi.android.tv.player.extractor;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.IBinder;
import android.os.SystemClock;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.utils.UrlUtil;
import com.forcetech.Util;
import com.github.catvod.net.OkHttp;
import com.google.common.net.HttpHeaders;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.regex.Pattern;

public class Force implements Source.Extractor, ServiceConnection {

    private static final Pattern PATTERN = Pattern.compile("(?i)(p[2-9]p|mitv)");
    private final Set<String> set = ConcurrentHashMap.newKeySet();

    @Override
    public boolean match(Uri uri) {
        return PATTERN.matcher(UrlUtil.scheme(uri)).find();
    }

    @Override
    public String fetch(String url) throws Exception {
        // The bundled Forcetech service has no ARM64 implementation. Do not wait for a dead binder.
        if (android.os.Process.is64Bit()) throw new com.fongmi.android.tv.exception.ExtractException(
                App.get().getString(com.fongmi.tv.core.R.string.error_force_unsupported));
        String scheme = Util.scheme(url);
        if (!set.contains(scheme) && !App.get().bindService(Util.intent(App.get(), scheme), this, Context.BIND_AUTO_CREATE)) {
            throw new java.io.IOException("Forcetech service unavailable");
        }
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (!set.contains(scheme)) {
            if (SystemClock.elapsedRealtime() >= deadline) throw new java.net.SocketTimeoutException();
            Thread.sleep(25);
        }
        Uri uri = UrlUtil.uri(url);
        int port = Util.port(scheme);
        String id = uri.getLastPathSegment();
        String cmd = "http://127.0.0.1:" + port + "/cmd.xml?cmd=switch_chan&server=" + uri.getHost() + ":" + uri.getPort() + "&id=" + id;
        OkHttp.string(cmd, Map.of(HttpHeaders.USER_AGENT, "MTV"));
        return "http://127.0.0.1:" + port + "/" + id;
    }

    @Override
    public void stop() {
    }

    @Override
    public void exit() {
        try {
            if (!set.isEmpty()) App.get().unbindService(this);
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            set.clear();
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
        set.add(Util.trans(name));
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        set.remove(Util.trans(name));
    }
}
