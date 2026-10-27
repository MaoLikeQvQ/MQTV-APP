package com.fongmi.android.tv.model;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.BundledSources;
import com.fongmi.android.tv.api.config.MobileHomeFeed;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.utils.Task;

import java.util.concurrent.Future;

/** Owns the one-time setup independently of Activity recreation. */
public class HomeInitializationViewModel extends ViewModel {
    public record State(int percent, String message, boolean ready, boolean failed) {
        public boolean showInitialization() { return !ready && (percent > 0 || failed); }
    }

    private final MutableLiveData<State> state = new MutableLiveData<>(
            new State(0, "", false, false));
    private Future<?> task;

    public LiveData<State> state() { return state; }

    public void start() {
        if (task != null && !task.isDone()) return;
        if (state.getValue() != null && state.getValue().ready()) return;
        state.setValue(new State(0, "", false, false));
        task = Task.submit(() -> {
            try {
                BundledSources.seed();
                if (!MobileHomeFeed.initialized()) {
                    report(5, App.get().getString(R.string.phone_init_downloading));
                    ResourceUpdates.ensureAvailable();
                    MobileHomeFeed.initialize((completed, total, name) -> report(15 + completed * 80 / total,
                            completed == total ? App.get().getString(R.string.phone_init_saving)
                                    : App.get().getString(R.string.phone_init_channel, name, completed + 1, total)));
                }
                state.postValue(new State(100, App.get().getString(R.string.phone_init_done), true, false));
            } catch (Exception e) {
                if (Thread.currentThread().isInterrupted()) return;
                android.util.Log.w("HomeInitialization", "Home setup failed", e);
                State previous = state.getValue();
                state.postValue(new State(previous == null ? 0 : previous.percent(),
                        App.get().getString(R.string.phone_init_failed), false, true));
            }
        });
    }

    private void report(int percent, String message) {
        state.postValue(new State(percent, message, false, false));
    }

    @Override protected void onCleared() {
        if (task != null) task.cancel(true);
    }
}
