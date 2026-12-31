package com.fongmi.android.tv;

import android.view.View;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;

import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.update.ApkDelta;
import com.fongmi.android.tv.update.UpdatePackageVerifier;
import com.fongmi.android.tv.update.UpdateService;
import com.fongmi.android.tv.update.UpdateStatus;
import com.fongmi.android.tv.utils.Download;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;
import com.github.catvod.utils.Path;

import java.io.File;
import java.lang.ref.WeakReference;

public final class Updater implements Download.Callback, UpdateListener {
    private static final class Holder { private static final Updater INSTANCE = new Updater(); }
    public static Updater create() { return Holder.INSTANCE; }

    private final UpdateStatus state = new UpdateStatus();
    private WeakReference<DialogFragment> dialog = new WeakReference<>(null);
    private UpdateService.Offer pending;
    private boolean manual;
    private boolean incremental;

    private Updater() {}
    public LiveData<UpdateStatus.State> state() { return state; }
    public void registerDialog(DialogFragment value) { dialog = new WeakReference<>(value); }

    public Updater force() {
        manual = true;
        return this;
    }

    public void start(FragmentActivity activity) {
        boolean requested = manual;
        manual = false;
        if (pending == null) {
            state.check(activity, requested, this::offer);
        } else if (requested && state.getValue().ready()) {
            verify(Path.cache("update.apk"), true);
        } else if (requested) {
            offer(activity, pending);
        }
    }

    private void offer(FragmentActivity activity, UpdateService.Offer update) {
        pending = update;
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || activity.getSupportFragmentManager().isStateSaved()) return;
        var current = dialog.get();
        if (current == null || !current.isAdded())
            registerDialog(UpdateDialog.show(activity, update.version(), update.notes()));
    }

    @Override public void onConfirm(View view) {
        if (pending == null) {
            dismiss();
            Notify.show(R.string.update_recheck);
            return;
        }
        if (state.getValue().downloading()) return;
        download(pending.delta() != null);
    }

    private void download(boolean useDelta) {
        incremental = useDelta;
        var client = UpdateService.client();
        if (UpdateService.githubEnabled()) {
            // Release assets redirect to HTTPS storage. Custom update endpoints stay redirect-free.
            client = client.newBuilder().followRedirects(true).followSslRedirects(false).build();
        }
        var url = UpdateDialog.downloadUrl(dialog.get(), useDelta ? pending.delta().url() : pending.url());
        state.downloading(0);
        try {
            Download.create(url, Path.cache(useDelta ? "update.mqd" : "update.apk")).client(client)
                    .maxBytes(useDelta ? pending.delta().size() : pending.size()).start(this);
        } catch (RuntimeException e) { error("无法开始下载，请稍后重试"); }
    }

    @Override public void onCancel(View view) { dismiss(); }

    private void dismiss() {
        var current = dialog.get();
        dialog.clear();
        if (current != null) current.dismissAllowingStateLoss();
    }

    @Override public void progress(int progress) { state.downloading(Math.min(progress, 99)); }

    @Override public void error(String msg) {
        if (incremental) {
            fallback();
            return;
        }
        state.available(pending.version());
        dismiss();
        Notify.show("更新下载失败，请重新选择下载线路或稍后重试");
    }

    private void fallback() {
        Path.cache("update.mqd").delete();
        Notify.show("增量更新失败，正在下载完整安装包");
        download(false);
    }

    @Override public void success(File file) { verify(Path.cache("update.apk"), false); }

    private void verify(File file, boolean install) {
        var item = pending;
        boolean applyDelta = incremental && !install;
        state.downloading(100);
        Task.execute(() -> {
            try {
                if (applyDelta) {
                    File patch = Path.cache("update.mqd");
                    ApkDelta.apply(new File(App.get().getApplicationInfo().sourceDir), patch,
                            item.delta().hash(), item.delta().size(), file, item.size());
                    patch.delete();
                }
                UpdatePackageVerifier.verify(file, item.hash(), item.size(), item.code());
                App.post(() -> {
                    incremental = false;
                    var prompt = dialog.get();
                    boolean visible = prompt != null && prompt.isResumed();
                    state.ready();
                    dismiss();
                    if (install || visible) {
                        try { FileUtil.openFile(file); }
                        catch (RuntimeException error) { Notify.show("无法打开系统安装程序，安装包已保留"); }
                    } else Notify.show("更新已下载，可在设置中安装");
                });
            } catch (Exception error) {
                file.delete();
                App.post(() -> {
                    if (applyDelta) {
                        fallback();
                        return;
                    }
                    state.available(item.version());
                    dismiss();
                    Notify.show("安装包校验失败，请重新下载");
                });
            }
        });
    }
}
