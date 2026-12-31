package com.fongmi.android.tv.webui.service;

import com.fongmi.tv.core.TvCore;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import com.fongmi.android.tv.utils.Util;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;

/** Background cache inventory and explicitly requested system screens. No path comes from JS. */
public final class NativeLibraryTools {
    private NativeLibraryTools() {}

    /** Call on a worker. Device discovery and media handoff belong to the active player session. */
    public static JSONObject status(Context context) throws JSONException {
        File cache = context.getCacheDir();
        NativeCacheUsage usage = cache == null ? new NativeCacheUsage(0, 0, false) : NativeCacheUsage.read(cache.toPath());
        boolean receiver = "leanback".equals(TvCore.options().flavor());
        JSONObject cast = new JSONObject()
                .put("sender", "mobile".equals(TvCore.options().flavor()))
                .put("receiver", receiver)
                .put("receiverName", receiver ? Util.getDeviceName() : "");
        return new JSONObject()
                .put("cacheBytes", usage.cacheBytes())
                .put("playbackCacheBytes", usage.playbackCacheBytes())
                .put("otherCacheBytes", usage.cacheBytes() - usage.playbackCacheBytes())
                .put("availableBytes", cache == null ? 0 : cache.getUsableSpace())
                .put("complete", usage.complete())
                .put("offlineDownloads", NativeOfflineService.supported())
                .put("systemDownloads", supported(context, "downloads"))
                .put("systemStorage", supported(context, "storage"))
                .put("cast", cast);
    }

    private static Intent intent(Context context, String target) {
        return switch (target) {
            case "downloads" -> new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            case "storage" -> new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.getPackageName(), null));
            default -> throw new IllegalArgumentException("不支持的系统操作");
        };
    }

    private static boolean supported(Context context, String target) {
        return intent(context, target).resolveActivity(context.getPackageManager()) != null;
    }

    /** Launch only from a live foreground host and report launch, never a completed cleanup. */
    public static JSONObject open(Activity activity, String target) throws JSONException {
        if (activity.isFinishing() || activity.isDestroyed()) throw new IllegalStateException("页面已关闭");
        if (target == null || !supported(activity, target)) throw new IllegalArgumentException("系统不支持此操作");
        try {
            activity.startActivity(intent(activity, target));
            return new JSONObject().put("handled", true);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            throw new IllegalArgumentException("系统不支持此操作");
        }
    }
}
