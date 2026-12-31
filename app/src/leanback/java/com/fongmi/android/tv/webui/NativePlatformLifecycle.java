package com.fongmi.android.tv.webui;

import android.util.DisplayMetrics;

import me.jessyan.autosize.AutoSize;
import me.jessyan.autosize.AutoSizeConfig;

final class NativePlatformLifecycle {
    static void start(NativeAppActivity activity) {
        // Yoga and Android text measurement must use the same density. The fixed
        // 960 dp design width still applies to the native player activities.
        var manager = AutoSizeConfig.getInstance().getExternalAdaptManager();
        if (!manager.isCancelAdapt(NativeAppActivity.class)) manager.addCancelAdaptOfActivity(NativeAppActivity.class);
        AutoSize.cancelAdapt(activity);
        restoreDisplayDensity(activity);
        com.fongmi.android.tv.service.DLNARendererService.start(activity);
    }

    // AutoSize.cancelAdapt restores the density from process startup, even after switching TV modes.
    @SuppressWarnings("deprecation")
    static void restoreDisplayDensity(NativePlaybackHost activity) {
        var display = new DisplayMetrics();
        activity.getWindowManager().getDefaultDisplay().getRealMetrics(display);
        var metrics = activity.getResources().getDisplayMetrics();
        if (metrics.densityDpi == display.densityDpi) return;
        metrics.densityDpi = display.densityDpi;
        metrics.density = display.density;
        metrics.scaledDensity = display.density * activity.getResources().getConfiguration().fontScale;
    }

    static void openReceiver(NativeAppActivity activity) {
        activity.startActivity(new android.content.Intent(activity, com.fongmi.android.tv.ui.activity.ReceiverActivity.class));
    }
}
