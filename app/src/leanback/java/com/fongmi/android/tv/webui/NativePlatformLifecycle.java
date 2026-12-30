package com.fongmi.android.tv.webui;

import me.jessyan.autosize.AutoSize;
import me.jessyan.autosize.AutoSizeConfig;

final class NativePlatformLifecycle {
    static void start(NativeAppActivity activity) {
        // Yoga and Android text measurement must use the same density. The fixed
        // 960 dp design width still applies to the native player activities.
        var manager = AutoSizeConfig.getInstance().getExternalAdaptManager();
        if (!manager.isCancelAdapt(NativeAppActivity.class)) manager.addCancelAdaptOfActivity(NativeAppActivity.class);
        AutoSize.cancelAdapt(activity);
        com.fongmi.android.tv.service.DLNARendererService.start(activity);
    }

    static void openReceiver(NativeAppActivity activity) {
        activity.startActivity(new android.content.Intent(activity, com.fongmi.android.tv.ui.activity.ReceiverActivity.class));
    }
}
