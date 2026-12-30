package com.fongmi.android.tv;

import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Download;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.update.UpdateService;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.UpdateCache;
import com.github.catvod.utils.Path;

import java.io.File;

public class Updater implements Download.Callback, UpdateListener {

    private Download download;
    private String expectedHash = "";
    private long expectedSize;
    private static final java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicBoolean checking = new java.util.concurrent.atomic.AtomicBoolean();
    private boolean manual;
    private boolean ownsDownload;
    private java.lang.ref.WeakReference<androidx.fragment.app.DialogFragment> dialog = new java.lang.ref.WeakReference<>(null);
    public record State(boolean downloading, int progress, boolean ready) {}
    private final androidx.lifecycle.MutableLiveData<State> state = new androidx.lifecycle.MutableLiveData<>(new State(false, 0, false));
    public androidx.lifecycle.LiveData<State> state() { return state; }
    public void registerDialog(androidx.fragment.app.DialogFragment value) { dialog = new java.lang.ref.WeakReference<>(value); }
    private static final class Holder { private static final Updater INSTANCE = new Updater(); }

    private Updater() {}

    public static Updater create() {
        return Holder.INSTANCE;
    }

    private File getFile() {
        return Path.cache("update.apk");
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
        if (!UpdateService.enabled() || (!requested && !Setting.getUpdate()) || !canShow(activity)) return;
        if (active.get()) {
            if (requested) Notify.show("更新正在处理中，请稍候");
            return;
        }
        if (!checking.compareAndSet(false, true)) {
            if (requested) Notify.show("正在检查更新，请稍后再试");
            return;
        }
        if (requested) Notify.show(R.string.update_check);
        try { Task.execute(() -> doInBackground(new java.lang.ref.WeakReference<>(activity), requested)); }
        catch (RuntimeException error) { checking.set(false); throw error; }
    }

    private void doInBackground(java.lang.ref.WeakReference<FragmentActivity> host, boolean requested) {
        try {
            var update = UpdateService.check();
            if (update == null) {
                if (requested) App.post(() -> Notify.show("当前已是兼容的最新版本"));
                return;
            }
            App.post(() -> offer(host.get(), update));
        } catch (Exception e) {
            if (requested) App.post(() -> Notify.show("检查更新失败，请稍后重试"));
        } finally { checking.set(false); }
    }

    private static boolean canShow(FragmentActivity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && !activity.getSupportFragmentManager().isStateSaved();
    }

    private void offer(FragmentActivity activity, UpdateService.Offer update) {
        if (!canShow(activity) || active.get()) return;
        expectedHash = update.hash();
        expectedSize = update.size();
        download = Download.create(update.url(), getFile()).client(UpdateService.client()).maxBytes(expectedSize);
        state.setValue(new State(false, 0, false));
        dismiss();
        registerDialog(UpdateDialog.show(activity, update.version(), update.notes()));
    }

    @Override
    public void onConfirm(View view) {
        var prompt = dialog.get();
        if (prompt == null || !canShow(prompt.getActivity())) return;
        if (download == null) {
            dismiss();
            Notify.show(R.string.update_recheck);
            return;
        }
        if (!active.compareAndSet(false, true)) {
            Notify.show("更新正在处理中，请稍候");
            return;
        }
        if (view != null) view.setEnabled(false);
        state.setValue(new State(true, 0, false));
        ownsDownload = true;
        Task.execute(() -> {
            boolean cached = UpdateCache.matches(getFile(), expectedHash, expectedSize);
            App.post(() -> {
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
        dismiss();
    }

    private void dismiss() {
        var current = dialog.get();
        dialog.clear();
        if (current != null) current.dismissAllowingStateLoss();
    }

    @Override
    public void progress(int progress) {
        state.setValue(new State(ownsDownload, progress, false));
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
        Task.execute(() -> {
            boolean verified = UpdateCache.matches(file, expectedHash, expectedSize);
            if (!verified) file.delete();
            App.post(() -> {
                active.set(false);
                state.setValue(new State(false, verified ? 100 : 0, verified));
                if (verified) FileUtil.openFile(file);
                else Notify.show("安装包校验失败，请重新下载");
            });
        });
        dismiss();
    }
}
