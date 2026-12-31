package com.fongmi.android.tv.update;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.MutableLiveData;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;

import java.lang.ref.WeakReference;
import java.util.function.BiConsumer;

/** Only public display values travel to React Native. Download URLs and files stay native. */
public final class UpdateStatus extends MutableLiveData<UpdateStatus.State> {
    public record State(String version, boolean checking, boolean downloading, int progress, boolean ready) {}
    private static final State IDLE = new State("", false, false, 0, false);
    private boolean automaticCheckStarted;

    public UpdateStatus() { super(IDLE); }

    public void reset() { setValue(IDLE); }
    public void available(String version) { setValue(new State(version, false, false, 0, false)); }
    public void downloading(int progress) { setValue(new State(getValue().version(), false, true, progress, false)); }
    public void ready() { setValue(new State(getValue().version(), false, false, 100, true)); }

    public void check(FragmentActivity activity, boolean manual,
                      BiConsumer<FragmentActivity, UpdateService.Offer> onOffer) {
        if (!UpdateService.enabled() || getValue().checking()) return;
        if (!manual && (automaticCheckStarted || !Setting.getUpdate())) return;
        automaticCheckStarted = true;
        String device = "leanback".equals(BuildConfig.FLAVOR) ? "TV" :
                activity.getResources().getConfiguration().smallestScreenWidthDp >= 600 ? "Tablet" : "Phone";
        var host = new WeakReference<>(activity);
        setValue(new State("", true, false, 0, false));
        Task.execute(() -> {
            try {
                var update = UpdateService.check(device);
                App.post(() -> {
                    if (update == null) {
                        reset();
                        if (manual) Notify.show("暂无可用的新版本");
                        return;
                    }
                    available(update.version());
                    onOffer.accept(host.get(), update);
                });
            } catch (Exception error) {
                App.post(() -> {
                    reset();
                    if (manual) Notify.show("检查更新失败，请检查网络后重试");
                });
            }
        });
    }
}
