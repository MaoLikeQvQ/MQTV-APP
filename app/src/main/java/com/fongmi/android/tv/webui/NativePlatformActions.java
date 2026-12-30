package com.fongmi.android.tv.webui;

import android.content.Intent;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.update.UpdateService;
import org.json.JSONObject;

/** Explicit platform operations; no Java class, file path or arbitrary Intent is accepted from JS. */
final class NativePlatformActions {
    static JSONObject execute(NativeAppActivity activity, String action, JSONObject params) throws Exception {
        switch (action) {
            case "update.check":
                if (!UpdateService.enabled()) throw new IllegalArgumentException(UpdateService.DISABLED);
                Updater.create().force().start(activity);
                return new JSONObject().put("handled", true);
            case "platform.open":
                if ("receiver".equals(params.optString("target"))) {
                    NativePlatformLifecycle.openReceiver(activity);
                    return new JSONObject().put("handled", true);
                }
                if (!"files".equals(params.optString("target")))
                    return com.fongmi.android.tv.webui.service.NativeLibraryTools.open(activity, params.optString("target"));
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (activity.getPackageManager().queryIntentActivities(picker, 0).isEmpty())
                    picker.setClass(activity, com.fongmi.android.tv.ui.activity.FileActivity.class);
                activity.startActivityForResult(picker, 614);
                return new JSONObject().put("handled", true);
            default: throw new IllegalArgumentException("不支持的系统操作");
        }
    }
}
