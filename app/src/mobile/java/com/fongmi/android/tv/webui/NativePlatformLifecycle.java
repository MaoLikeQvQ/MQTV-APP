package com.fongmi.android.tv.webui;
final class NativePlatformLifecycle {
    static void start(NativeAppActivity activity) {
        com.fongmi.android.tv.utils.Util.showSystemUI(activity);
        var controller = androidx.core.view.WindowCompat.getInsetsController(activity.getWindow(), activity.getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);
    }
}
