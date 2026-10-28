package com.fongmi.android.tv;

import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Download;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Github;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.UpdateCache;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Path;

import org.json.JSONObject;

import java.io.File;

public class Updater implements Download.Callback, UpdateListener {

    private Download download;
    private String expectedHash = "";
    private long expectedSize;
    private static final java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicBoolean checking = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile boolean manual;
    private volatile boolean canceled;
    private boolean ownsDownload;
    private java.lang.ref.WeakReference<androidx.fragment.app.DialogFragment> dialog = new java.lang.ref.WeakReference<>(null);
    public record State(boolean downloading, int progress, boolean ready) {}
    private final androidx.lifecycle.MutableLiveData<State> state = new androidx.lifecycle.MutableLiveData<>(new State(false, 0, false));
    public androidx.lifecycle.LiveData<State> state() { return state; }
    public void registerDialog(androidx.fragment.app.DialogFragment value) { dialog = new java.lang.ref.WeakReference<>(value); }
    private static final class Holder { private static final Updater INSTANCE = new Updater(); }

    private Updater() {
        this.download = Download.create(getApk(), getFile());
    }

    public static Updater create() {
        return Holder.INSTANCE;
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
        if (!Setting.getUpdate() || active.get() || !canShow(activity) || !checking.compareAndSet(false, true)) return;
        try { Task.execute(() -> doInBackground(new java.lang.ref.WeakReference<>(activity))); }
        catch (RuntimeException error) { checking.set(false); throw error; }
    }

    private void doInBackground(java.lang.ref.WeakReference<FragmentActivity> host) {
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
                String hash = update.getString("sha256");
                long size = update.getLong("size");
                if (!hash.matches("(?i)[0-9a-f]{64}") || size <= 0 || size > 500L * 1024 * 1024)
                    throw new Exception("更新包信息无效");
                App.post(() -> offer(host.get(), url, hash, size, update.optString("versionName"), update.optString("notes")));
                return;
            }
            JSONObject object = new JSONObject(OkHttp.string(getJson()));
            String name = object.optString("name");
            String desc = object.optString("desc");
            int code = object.optInt("code");
            if (code <= BuildConfig.VERSION_CODE) return;
            App.post(() -> offer(host.get(), getApk(), "", 0, name, desc));
        } catch (Exception e) {
            e.printStackTrace();
            if (manual) App.post(() -> Notify.show("检查更新失败，请稍后重试"));
        } finally { checking.set(false); }
    }

    private static boolean canShow(FragmentActivity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && !activity.getSupportFragmentManager().isStateSaved();
    }

    private void offer(FragmentActivity activity, String url, String hash, long size, String version, String desc) {
        if (!canShow(activity) || active.get()) return;
        // Publish one coherent offer on the UI thread. A confirmed download freezes these fields.
        expectedHash = hash;
        expectedSize = size;
        download = size > 0 ? Download.create(url, getFile()).maxBytes(size) : Download.create(url, getFile());
        state.setValue(new State(false, 0, false));
        show(activity, version, desc);
    }

    private void show(FragmentActivity activity, String version, String desc) {
        if (!canShow(activity)) return;
        dismiss();
        java.lang.ref.WeakReference<FragmentActivity> host = new java.lang.ref.WeakReference<>(activity);
        registerDialog(com.fongmi.android.tv.ui.dialog.ReactUpdateDialog.create()
                .versions(BuildConfig.VERSION_NAME, version).notes(desc).initialState(state.getValue())
                .listener(this).fallback(() -> showNativeFallback(host.get())).show(activity));
    }

    @Override
    public void onConfirm(View view) {
        var prompt = dialog.get();
        if (prompt == null || !canShow(prompt.getActivity())) return;
        if (!active.compareAndSet(false, true)) {
            Notify.show("更新正在处理中，请稍候");
            return;
        }
        if (view != null) view.setEnabled(false);
        state.setValue(new State(true, 0, false));
        ownsDownload = true;
        canceled = false;
        Task.execute(() -> {
            boolean cached = UpdateCache.matches(getFile(), expectedHash, expectedSize);
            App.post(() -> {
                if (canceled) return;
                if (cached) {
                    ownsDownload = false;
                    active.set(false);
                    state.setValue(new State(false, 100, true));
                    FileUtil.openFile(getFile());
                    dismiss();
                } else download.start(this);
            });
        });
    }

    @Override
    public void onCancel(View view) {
        Setting.putUpdate(false);
        // Closing React UI does not cancel an already confirmed native download.
        dismiss();
    }

    public void showNativeFallback(FragmentActivity activity) {
        dismiss();
        if (!canShow(activity)) return;
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle("更新界面加载失败")
                .setMessage("请更新系统 WebView 后重新检查版本。")
                .setNegativeButton("关闭", (prompt, which) -> prompt.dismiss())
                .setPositiveButton("系统 WebView 设置", (prompt, which) -> {
                    var provider = androidx.webkit.WebViewCompat.getCurrentWebViewPackage(activity);
                    if (provider != null) {
                        android.content.Intent intent = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + provider.packageName));
                        if (intent.resolveActivity(activity.getPackageManager()) != null) activity.startActivity(intent);
                    }
                }).show();
    }

    private void dismiss() {
        var current = dialog.get();
        dialog.clear();
        if (current != null) current.dismissAllowingStateLoss();
    }

    @Override
    public void progress(int progress) {
        state.setValue(new State(ownsDownload, progress, false));
        if (dialog.get() instanceof com.fongmi.android.tv.ui.dialog.UpdateProgressPresenter presenter) presenter.setProgress(progress);
    }

    @Override
    public void error(String msg) {
        state.setValue(new State(false, 0, false));
        ownsDownload = false;
        active.set(false);
        Notify.show(msg);
        dismiss();
    }

    @Override
    public void success(File file) {
        state.setValue(new State(true, 100, false));
        ownsDownload = false;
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
                    if (expectedSize > 0 && file.length() != expectedSize) throw new Exception("安装包大小不符，请重新下载");
                    App.post(() -> { active.set(false); state.setValue(new State(false, 100, true)); FileUtil.openFile(file); });
                } catch (Exception e) {
                    file.delete();
                    active.set(false);
                    App.post(() -> { state.setValue(new State(false, 0, false)); Notify.show(e.getMessage()); });
                }
            });
        } else { active.set(false); state.setValue(new State(false, 100, true)); FileUtil.openFile(file); }
        dismiss();
    }
}
