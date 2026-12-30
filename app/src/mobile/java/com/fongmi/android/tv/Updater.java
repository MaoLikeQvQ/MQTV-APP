package com.fongmi.android.tv;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;

import androidx.core.app.NotificationCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.update.UpdatePackageVerifier;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.update.UpdateService;
import com.fongmi.android.tv.webui.NativeAppActivity;
import com.fongmi.android.tv.utils.Notify;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;

/** Mobile updates belong to the system download service, never to the lifetime of a dialog. */
public final class Updater implements UpdateListener {
    public record State(boolean downloading, int progress, boolean ready) {}
    private static final String CHANNEL = "app-updates";
    private static final int NOTIFICATION_ID = 9528;
    private static final class Holder { private static final Updater INSTANCE = new Updater(); }
    public static Updater create() { return Holder.INSTANCE; }

    @androidx.annotation.Keep
    private static final class PackageUpdate {
        String url = "", hash = "", version = "", notes = "";
        long size, code, downloadId = -1;
        boolean ready, nextLaunch;
    }

    private final MutableLiveData<State> state = new MutableLiveData<>(new State(false, 0, false));
    private final AtomicBoolean polling = new AtomicBoolean();
    private final AtomicBoolean verifying = new AtomicBoolean();
    private final AtomicBoolean checking = new AtomicBoolean();
    private final java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Runnable poll = () -> refresh(null);
    private volatile PackageUpdate pending;
    private WeakReference<DialogFragment> dialog = new WeakReference<>(null);
    private androidx.appcompat.app.AlertDialog installDialog;
    private boolean manual, launchHandled, permissionPending, offeredReady;
    private boolean installOnReturn, installUiVisible;
    private final AtomicBoolean startingDownload = new AtomicBoolean();
    private final Runnable markBackground = () -> {
        if (App.activity() == null && pending != null && pending.ready && pending.nextLaunch && !installUiVisible)
            installOnReturn = true;
    };

    private Updater() {
        try { pending = App.gson().fromJson(preferences().getString("pending", ""), PackageUpdate.class); }
        catch (Exception e) { android.util.Log.w("Updater", "Cannot restore pending update", e); }
        if (pending != null && pending.code > 0 && pending.code <= BuildConfig.VERSION_CODE) clear();
        if (pending != null) state.setValue(new State(!pending.ready && pending.downloadId >= 0, 0, pending.ready));
    }

    public LiveData<State> state() { return state; }
    private SharedPreferences preferences() { return App.get().getSharedPreferences("mobile-app-update", Context.MODE_PRIVATE); }
    private DownloadManager manager() { return App.get().getSystemService(DownloadManager.class); }
    private File file(PackageUpdate item) {
        File directory = App.get().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) throw new IllegalStateException("更新下载目录不可用");
        return new File(directory, "update-" + item.code + ".apk");
    }
    private void save() { preferences().edit().putString("pending", App.gson().toJson(pending)).commit(); }
    private void clear() {
        PackageUpdate old = pending;
        pending = null;
        preferences().edit().remove("pending").commit();
        if (old != null && old.downloadId >= 0) manager().remove(old.downloadId);
        if (old != null) file(old).delete();
        state.postValue(new State(false, 0, false));
    }

    public Updater force() {
        if (!UpdateService.enabled()) {
            Notify.show(UpdateService.DISABLED);
            return this;
        }
        manual = true;
        return this;
    }

    public void start(FragmentActivity activity) {
        boolean requested = manual;
        manual = false;
        if (pending != null && pending.downloadId >= 0) {
            if (!launchHandled) {
                launchHandled = true;
                // Only a new process/startup consumes the user's "next launch" choice.
                if (pending.ready && pending.nextLaunch) { requestInstall(activity); return; }
            }
            if (pending.ready && (requested || !pending.nextLaunch)) offerInstall(activity);
            else {
                if (requested) show(activity);
                refresh(null);
            }
            return;
        }
        launchHandled = true;
        if (!UpdateService.enabled() || (!requested && !Setting.getUpdate())) return;
        if (!checking.compareAndSet(false, true)) {
            if (requested) Notify.show("正在检查更新，请稍后再试");
            return;
        }
        if (requested) Notify.show(R.string.update_check);
        worker.execute(() -> {
            try {
                PackageUpdate candidate = check();
                App.post(() -> {
                    if (candidate == null) {
                        if (requested) Notify.show("当前已是兼容的最新版本");
                    } else if (pending == null || pending.downloadId < 0) {
                        pending = candidate;
                        if (canShow(activity)) show(activity);
                    }
                });
            } catch (Exception e) {
                android.util.Log.w("Updater", "Update check failed");
                if (requested) App.post(() -> Notify.show("检查更新失败，请稍后重试"));
            } finally { checking.set(false); }
        });
    }

    private PackageUpdate check() throws Exception {
        var offer = UpdateService.check();
        if (offer == null) return null;
        PackageUpdate item = new PackageUpdate();
        item.url = offer.url();
        item.hash = offer.hash();
        item.size = offer.size();
        item.code = offer.code();
        item.version = offer.version();
        item.notes = offer.notes();
        return item;
    }

    private boolean canShow(FragmentActivity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && !activity.getSupportFragmentManager().isStateSaved();
    }

    private void show(FragmentActivity activity) {
        if (pending == null || !canShow(activity)) return;
        DialogFragment current = dialog.get();
        if (current != null && current.isAdded()) return;
        registerDialog(UpdateDialog.show(activity, pending.version, pending.notes));
    }

    public void registerDialog(DialogFragment active) {
        dialog = new WeakReference<>(active);
    }

    @Override public void onConfirm(View view) {
        PackageUpdate item = pending;
        if (item == null) {
            dismissDownload();
            Notify.show(R.string.update_recheck);
            return;
        }
        if (item.downloadId >= 0 || !startingDownload.compareAndSet(false, true)) return;
        try {
            if (pending != item || item.downloadId >= 0) return;
            file(item).delete();
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(item.url))
                    .setTitle(App.get().getString(R.string.app_name) + " " + item.version)
                    .setDescription(App.get().getString(R.string.update_in_background))
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverMetered(true).setDestinationUri(Uri.fromFile(file(item)));
            item.downloadId = manager().enqueue(request);
            save();
            state.setValue(new State(true, 0, false));
            refresh(null);
        } catch (Exception e) { fail("无法开始下载，请稍后重试"); }
        finally { startingDownload.set(false); }
    }

    @Override public void onCancel(View view) {
        // Dismissing UI must never cancel a task the user has already started.
        DialogFragment current = dialog.get();
        if (current != null) current.dismiss();
    }

    /** Activity resumes and DownloadManager completion broadcasts both reconcile the persisted task. */
    public void refresh(Runnable completion) {
        PackageUpdate item = pending;
        if (item == null || item.downloadId < 0) { if (completion != null) completion.run(); return; }
        if (item.ready) { if (completion != null) completion.run(); return; }
        if (!polling.compareAndSet(false, true)) { if (completion != null) completion.run(); return; }
        worker.execute(() -> {
            boolean verified = false;
            try (Cursor cursor = manager().query(new DownloadManager.Query().setFilterById(item.downloadId))) {
                if (cursor == null || !cursor.moveToFirst()) throw new Exception("更新下载已移除，请重新下载");
                int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if (status == DownloadManager.STATUS_FAILED) throw new Exception("更新下载失败，请重新下载");
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    verified = true;
                    verify(item, completion);
                    return;
                }
                long bytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                if (item.size > 0 && bytes > item.size) throw new Exception("安装包大小超出预期，请重新下载");
                long total = item.size > 0 ? item.size : cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                int progress = total > 0 ? (int) Math.min(99, bytes * 100 / total) : -1;
                App.post(() -> {
                    if (pending != item) return;
                    state.setValue(new State(true, progress, false));
                    if (App.activity() != null) App.post(poll, 500);
                });
            } catch (Exception e) { App.post(() -> fail(e.getMessage())); }
            finally {
                polling.set(false);
                if (completion != null && !verified) completion.run();
            }
        });
    }

    private void verify(PackageUpdate item, Runnable completion) {
        if (!verifying.compareAndSet(false, true)) { if (completion != null) completion.run(); return; }
        App.post(() -> state.setValue(new State(true, 100, false)));
        try {
            UpdatePackageVerifier.verify(file(item), item.hash, item.size, item.code);
            App.post(() -> {
                if (pending != item) return;
                item.ready = true;
                save();
                state.setValue(new State(false, 100, true));
                dismissDownload();
                Activity activity = App.activity();
                if (activity instanceof FragmentActivity fragment && canShow(fragment)) offerInstall(fragment);
                else notifyReady(false);
            });
        } catch (Exception e) { App.post(() -> fail(e.getMessage())); }
        finally { verifying.set(false); if (completion != null) completion.run(); }
    }

    private void dismissDownload() {
        DialogFragment current = dialog.get();
        if (current != null && current.isAdded()) current.dismissAllowingStateLoss();
        dialog.clear();
    }

    private void fail(String message) {
        clear();
        dismissDownload();
        Notify.show(message == null ? "更新失败，请重新下载" : message);
    }

    public void paused() {
        markBackground.run();
    }

    public void resumed(FragmentActivity activity) {
        App.removeCallbacks(markBackground);
        boolean returnToInstall = installOnReturn;
        installOnReturn = false;
        boolean returningFromInstaller = installUiVisible;
        installUiVisible = false;
        App.get().getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        if (permissionPending) {
            permissionPending = false;
            if (Build.VERSION.SDK_INT < 26 || activity.getPackageManager().canRequestPackageInstalls()) requestInstall(activity);
            else Notify.show("未获得安装权限，安装包已保留");
        }
        if (returnToInstall && !returningFromInstaller && pending != null && pending.ready && pending.nextLaunch) {
            requestInstall(activity);
            return;
        }
        if (installDialog != null && installDialog.getContext() instanceof android.content.ContextWrapper wrapper
                && wrapper.getBaseContext() instanceof Activity old && (old.isFinishing() || old.isDestroyed())) installDialog = null;
        if (pending != null && !pending.ready) refresh(null);
        else if (pending != null && pending.ready && !pending.nextLaunch && !offeredReady) offerInstall(activity);
    }

    private void offerInstall(FragmentActivity activity) {
        if (pending == null || !pending.ready || !canShow(activity) || (installDialog != null && installDialog.isShowing())) return;
        offeredReady = true;
        installDialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
                .setTitle("更新已下载")
                .setMessage("安装包已下载完成，是否立即安装？")
                .setPositiveButton("立即安装", (dialog, which) -> requestInstall(activity))
                .setNegativeButton("下次启动安装", (dialog, which) -> defer())
                .setOnCancelListener(dialog -> defer())
                .create();
        installDialog.setOnDismissListener(dialog -> installDialog = null);
        installDialog.show();
    }

    private void defer() { if (pending != null) { pending.nextLaunch = true; save(); } }

    private void requestInstall(FragmentActivity activity) {
        PackageUpdate item = pending;
        if (item == null || !item.ready || !canShow(activity)) return;
        // Recheck the saved package before crossing the system installation boundary.
        worker.execute(() -> {
            try {
                UpdatePackageVerifier.verify(file(item), item.hash, item.size, item.code);
                App.post(() -> {
                    if (pending != item || !canShow(activity)) return;
                    try {
                        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
                            permissionPending = true;
                            installUiVisible = true;
                            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + BuildConfig.APPLICATION_ID)));
                            return;
                        }
                        item.nextLaunch = true;
                        save();
                        preferences().edit().putLong("returnAfterInstallVersion", item.code).commit();
                        Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(FileUtil.getShareUri(file(item)), "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        installUiVisible = true;
                        activity.startActivity(intent);
                    } catch (Exception e) { installUiVisible = false; Notify.show("无法打开系统安装程序，安装包已保留"); }
                });
            } catch (Exception e) { App.post(() -> fail(e.getMessage())); }
        });
    }

    private void notifyReady(boolean installed) {
        NotificationManager notifications = App.get().getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "应用更新", NotificationManager.IMPORTANCE_DEFAULT));
        Intent launch = new Intent(App.get(), NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(App.get(), NOTIFICATION_ID, launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        var notification = new NotificationCompat.Builder(App.get(), CHANNEL).setSmallIcon(R.drawable.ic_sync_download)
                .setContentTitle(installed ? "更新安装完成" : "更新已下载")
                .setContentText(installed ? "点击打开应用" : "点击打开应用并安装更新")
                .setAutoCancel(true).setContentIntent(content).build();
        try { androidx.core.app.NotificationManagerCompat.from(App.get()).notify(NOTIFICATION_ID, notification); }
        catch (SecurityException e) { android.util.Log.w("Updater", "Notification permission unavailable"); }
    }

    public void replaced() {
        // Only an installation explicitly initiated by this app requests a return to Home.
        long requested = preferences().getLong("returnAfterInstallVersion", -1);
        preferences().edit().remove("returnAfterInstallVersion").apply();
        if (requested != BuildConfig.VERSION_CODE) return;
        notifyReady(true);
        try { App.get().startActivity(new Intent(App.get(), NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)); }
        catch (Exception e) { android.util.Log.i("Updater", "System requires tapping the completion notification"); }
    }

    public void downloadCompleted(long id, Runnable completion) {
        if (pending == null || pending.downloadId != id) { completion.run(); return; }
        refresh(completion);
    }
}
