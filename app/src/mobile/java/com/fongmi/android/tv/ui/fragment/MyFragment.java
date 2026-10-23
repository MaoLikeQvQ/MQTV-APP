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
import java.text.DateFormat;
import java.util.Date;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.databinding.FragmentMyBinding;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.base.BaseFragment;

public class MyFragment extends BaseFragment {

    private FragmentMyBinding binding;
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
        long last = ResourceUpdates.lastUpdated();
        binding.resourceStatus.setText(running ? getString(R.string.phone_resource_updating)
                : last == 0 ? getString(R.string.phone_resource_never)
                : getString(R.string.phone_resource_last, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(last))));
    }

    private void updateResources() {
        binding.resources.setEnabled(false);
        binding.resourceStatus.setText(R.string.phone_resource_updating);
        Task.execute(() -> {
            String message;
            try {
                var result = ResourceUpdates.refresh();
                if (result.updated() > 0) ResourceUpdateJob.restartSchedule(App.get());
                message = App.get().getString(R.string.phone_resource_result, result.updated(), result.failed());
            } catch (Exception e) {
                android.util.Log.w("MyFragment", "Resource update failed", e);
                message = App.get().getString(R.string.phone_resource_failed);
            }
            String text = message;
            App.post(() -> {
                if (!isAdded() || getView() == null) return;
                showResourceStatus();
                VodConfig.get().init().load(new Callback() {
                    @Override public void error(String message) { Notify.show(message); }
                });
                binding.resourceStatus.setText(text);
                Notify.show(text);
            });
        });
    }

    @Override
    protected void initEvent() {
        binding.versionRow.setOnClickListener(v -> Updater.create().force().start(requireActivity()));
        binding.resources.setOnClickListener(v -> updateResources());
        binding.settings.setOnClickListener(v -> ((HomeActivity) requireActivity()).change(6));
    }
}
