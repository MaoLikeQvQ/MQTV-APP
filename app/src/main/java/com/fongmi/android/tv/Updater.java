package com.fongmi.android.tv;

import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.utils.Download;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Github;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Task;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Path;

import org.json.JSONObject;

import java.io.File;

public class Updater implements Download.Callback, UpdateListener {

    private Download download;
    private String expectedHash = "";
    private boolean manual;
    private UpdateDialog dialog;

    private Updater() {
        this.download = Download.create(getApk(), getFile());
    }

    public static Updater create() {
        return new Updater();
    }

    private File getFile() {
        return Path.cache("update.apk");
    }

    private String getJson() {
        return Github.getJson(BuildConfig.FLAVOR);
    }

    private String getApk() {
        return Github.getApk(BuildConfig.FLAVOR + "-" + (android.os.Process.is64Bit() ? "arm64_v8a" : "armeabi_v7a"));
    }

    public Updater force() {
        manual = true;
        Notify.show(R.string.update_check);
        Setting.putUpdate(true);
        return this;
    }

    public void start(FragmentActivity activity) {
        if (!Setting.getUpdate()) return;
        Task.execute(() -> doInBackground(activity));
    }

    private void doInBackground(FragmentActivity activity) {
        try {
            if (!BuildConfig.APP_UPDATE_URL.isEmpty()) {
                android.net.Uri endpoint = android.net.Uri.parse(BuildConfig.APP_UPDATE_URL).buildUpon()
                    .appendQueryParameter("packageName", BuildConfig.APPLICATION_ID)
                    .appendQueryParameter("versionCode", String.valueOf(BuildConfig.VERSION_CODE))
                    .appendQueryParameter("flavor", BuildConfig.FLAVOR)
                    .appendQueryParameter("sdk", String.valueOf(android.os.Build.VERSION.SDK_INT))
                    .appendQueryParameter("abis", android.text.TextUtils.join(",", android.os.Build.SUPPORTED_ABIS)).build();
                JSONObject update = new JSONObject(OkHttp.string(endpoint.toString()));
                if (update.has("error")) throw new Exception(update.optString("error"));
                if (!update.optBoolean("updateAvailable")) {
                    if (manual) App.post(() -> Notify.show("当前已是兼容的最新版本"));
                    return;
                }
                String url = new java.net.URL(new java.net.URL(BuildConfig.APP_UPDATE_URL), update.getString("downloadUrl")).toString();
                expectedHash = update.getString("sha256");
                download = Download.create(url, getFile()).maxBytes(update.getLong("size"));
                App.post(() -> show(activity, update.optString("versionName"), update.optString("notes")));
                return;
            }
            JSONObject object = new JSONObject(OkHttp.string(getJson()));
            String name = object.optString("name");
            String desc = object.optString("desc");
            int code = object.optInt("code");
            if (code <= BuildConfig.VERSION_CODE) return;
            App.post(() -> show(activity, name, desc));
        } catch (Exception e) {
            e.printStackTrace();
            if (manual) App.post(() -> Notify.show("检查更新失败，请稍后重试"));
        }
    }

    private void show(FragmentActivity activity, String version, String desc) {
        dismiss();
        dialog = UpdateDialog.create().title(ResUtil.getString(R.string.update_version, version)).desc(desc).listener(this).show(activity);
    }

    @Override
    public void onConfirm(View view) {
        view.setEnabled(false);
        download.start(this);
    }

    @Override
    public void onCancel(View view) {
        Setting.putUpdate(false);
        download.cancel();
        dismiss();
    }

    private void dismiss() {
        try {
            if (dialog != null) dialog.dismiss();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void progress(int progress) {
        if (dialog != null) dialog.setProgress(progress);
    }

    @Override
    public void error(String msg) {
        Notify.show(msg);
        dismiss();
    }

    @Override
    public void success(File file) {
        if (!expectedHash.isEmpty()) {
            Task.execute(() -> {
                try {
                    java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
                    try (java.io.InputStream input = new java.io.FileInputStream(file)) {
                        byte[] buffer = new byte[16384]; int count;
                        while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
                    }
                    StringBuilder hex = new StringBuilder();
                    for (byte value : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
                    if (!hex.toString().equalsIgnoreCase(expectedHash)) throw new Exception("安装包校验失败，请重新下载");
                    App.post(() -> FileUtil.openFile(file));
                } catch (Exception e) {
                    file.delete();
                    App.post(() -> Notify.show(e.getMessage()));
                }
            });
        } else FileUtil.openFile(file);
        dismiss();
    }
}
