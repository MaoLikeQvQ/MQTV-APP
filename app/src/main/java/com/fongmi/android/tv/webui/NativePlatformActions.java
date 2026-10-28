package com.fongmi.android.tv.webui;

import android.content.Intent;
import com.fongmi.android.tv.Updater;
import org.json.JSONObject;

/** Explicit platform operations; no Java class, file path or arbitrary Intent is accepted from JS. */
final class NativePlatformActions {
    static JSONObject execute(NativeAppActivity activity, String action, JSONObject params) throws Exception {
        var updater = Updater.create();
        switch (action) {
            case "update.state": {
                var state = updater.state().getValue();
                return new JSONObject().put("downloading", state != null && state.downloading())
                        .put("progress", state == null ? 0 : state.progress()).put("ready", state != null && state.ready());
            }
            case "update.check":
                updater.force().start(activity);
                return new JSONObject().put("handled", true);
            case "update.download":
            case "update.install":
                // The existing React update prompt performs explicit confirmation and package verification.
                throw new IllegalArgumentException("请在版本更新提示中确认下载或安装。");
            case "platform.open":
                if (!"files".equals(params.optString("target"))) throw new IllegalArgumentException("请从对应的 React 功能页面操作。");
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
