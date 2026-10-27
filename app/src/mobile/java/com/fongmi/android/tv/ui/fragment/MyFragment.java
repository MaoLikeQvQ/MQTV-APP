package com.fongmi.android.tv.ui.fragment;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.ResourceUpdateJob;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.Notify;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.databinding.FragmentMyBinding;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.base.BaseFragment;

public class MyFragment extends BaseFragment {

    private FragmentMyBinding binding;
    private static final int[] UPDATE_DAYS = {0, 1, 3, 7, 30};
    private final Runnable refreshStatus = this::showResourceStatus;

    public static MyFragment newInstance() {
        return new MyFragment();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return binding = FragmentMyBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        binding.version.setText(getString(R.string.phone_version_update) + " · " + BuildConfig.VERSION_NAME);
        showResourceStatus();
        Updater.create().state().observe(getViewLifecycleOwner(), state -> {
            if (state.downloading()) {
                var ring = new com.fongmi.android.tv.ui.custom.UpdateProgressDrawable(requireContext());
                ring.setProgress(state.progress());
                binding.versionIndicator.setImageDrawable(ring);
                binding.versionPercent.setText(Math.max(0, state.progress()) + "%");
            } else binding.versionIndicator.setImageResource(R.drawable.ic_list_chevron);
            binding.versionPercent.setVisibility(state.downloading() ? View.VISIBLE : View.GONE);
        });
    }

    @Override public void onResume() {
        super.onResume();
        showResourceStatus();
    }

    @Override public void onPause() {
        App.removeCallbacks(refreshStatus);
        super.onPause();
    }

    private void showResourceStatus() {
        if (binding == null) return;
        boolean running = ResourceUpdates.isRunning();
        binding.resources.setEnabled(!running);
        if (running && isResumed()) App.post(refreshStatus, 1000);
    }

    private int periodIndex() {
        for (int i = 0; i < UPDATE_DAYS.length; i++) if (UPDATE_DAYS[i] == ResourceUpdates.intervalDays()) return i;
        return 3;
    }

    private void chooseResourcePeriod() {
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.phone_resource_auto)
                .setSingleChoiceItems(R.array.phone_resource_periods, periodIndex(), (dialog, which) -> {
                    ResourceUpdates.setIntervalDays(UPDATE_DAYS[which]);
                    ResourceUpdateJob.restartSchedule(App.get());
                    showResourceStatus();
                    dialog.dismiss();
                }).setNegativeButton(R.string.dialog_negative, null).show();
    }

    private void updateResources() {
        binding.resources.setEnabled(false);
        Task.execute(() -> {
            boolean updated;
            try {
                var result = ResourceUpdates.refresh();
                if (result.updated() > 0) ResourceUpdateJob.restartSchedule(App.get());
                updated = true;
            } catch (Exception e) {
                android.util.Log.w("MyFragment", "Resource update failed", e);
                updated = false;
            }
            boolean success = updated;
            String text = App.get().getString(success ? R.string.phone_resource_result : R.string.phone_resource_failed);
            App.post(() -> {
                if (!isAdded() || getView() == null) return;
                showResourceStatus();
                if (success) VodConfig.get().init().load(new Callback() {
                    @Override public void error(String message) { android.util.Log.w("MyFragment", "Cannot reload resource configuration: " + message); }
                });
                Notify.show(text);
            });
        });
    }

    @Override
    protected void initEvent() {
        binding.versionRow.setOnClickListener(v -> Updater.create().force().start(requireActivity()));
        binding.resources.setOnClickListener(v -> updateResources());
        binding.resourcePeriod.setOnClickListener(v -> chooseResourcePeriod());
        binding.settings.setOnClickListener(v -> ((HomeActivity) requireActivity()).change(6));
    }
}
