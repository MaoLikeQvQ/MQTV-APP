package com.fongmi.tv.core;

import android.app.Activity;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.impl.ParseCallback;

import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** One process-wide host, installed before AndroidX Startup and background jobs run. */
public final class TvCore {
    private TvCore() {}

    public record Options(String applicationId, String flavor, String versionName, int versionCode,
                          boolean debug, String appUpdateUrl, String authBaseUrl,
                          String quarkAuthUrl, String ucAuthUrl) {}

    public interface Host {
        void startServer();
        String address();
        String address(String path);
        int deviceType();
        void show(String text);
        String configError(int message, Throwable cause);
        void openVideo(Activity activity, String url);
        void requestFile(FragmentActivity activity, Consumer<Boolean> result);
        WebParser createWebParser();
    }

    /** A parser may hold an Android WebView. ParseJob owns its lifetime. */
    public interface WebParser {
        WebParser start(String key, String from, Map<String, String> headers, String url, String click,
                        ParseCallback callback, boolean detect);
        void stop(boolean error);
        void destroy();
    }

    private record Runtime(Host host, Options options) {}
    private static volatile Runtime runtime;

    public static synchronized void install(Host host, Options options) {
        if (runtime != null) throw new IllegalStateException("TV core already initialized");
        runtime = new Runtime(Objects.requireNonNull(host), Objects.requireNonNull(options));
    }

    private static Runtime current() {
        Runtime value = runtime;
        if (value == null) throw new IllegalStateException("TV core requires Application.attachBaseContext");
        return value;
    }

    public static Host host() {
        return current().host();
    }

    public static Options options() {
        return current().options();
    }
}
