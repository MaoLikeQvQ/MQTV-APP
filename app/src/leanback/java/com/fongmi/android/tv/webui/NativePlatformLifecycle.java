package com.fongmi.android.tv.webui;
final class NativePlatformLifecycle {
    static void start(NativeAppActivity activity) {
        com.fongmi.android.tv.service.DLNARendererService.start(activity);
    }
}
