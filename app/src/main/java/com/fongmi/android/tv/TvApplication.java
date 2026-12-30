package com.fongmi.android.tv;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.custom.CustomWebView;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.tv.core.TvCore;

import java.util.Locale;
import java.util.function.Consumer;

/** Platform integrations shared by both renderers and device flavors. */
public class TvApplication extends App {
    public static Context chineseContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.SIMPLIFIED_CHINESE);
        return base.createConfigurationContext(config);
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(chineseContext(base));
    }

    @Override
    protected TvCore.Options coreOptions() {
        return new TvCore.Options(BuildConfig.APPLICATION_ID, BuildConfig.FLAVOR,
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.DEBUG,
                BuildConfig.APP_UPDATE_URL, BuildConfig.AUTH_BASE_URL,
                BuildConfig.QUARK_AUTH_URL, BuildConfig.UC_AUTH_URL);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Notify.createChannel();
    }

    @Override public void startServer() { Server.get().start(); }
    @Override public String address() { return Server.get().getAddress(); }
    @Override public String address(String path) { return Server.get().getAddress(path); }
    @Override public int deviceType() { return Product.getDeviceType(); }
    @Override public void show(String text) { Notify.show(text); }
    @Override public String configError(int message, Throwable cause) { return Notify.getError(message, cause); }
    @Override public void openVideo(Activity activity, String url) { VideoActivity.start(activity, url); }
    @Override public TvCore.WebParser createWebParser() { return CustomWebView.create(this); }

    @Override
    public void requestFile(FragmentActivity activity, Consumer<Boolean> result) {
        PermissionUtil.requestFile(activity, result);
    }
}
