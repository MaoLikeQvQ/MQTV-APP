package com.fongmi.android.tv.ui.dialog;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.databinding.DialogUpdateBinding;
import com.fongmi.android.tv.impl.UpdateListener;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class UpdateDialog extends BaseAlertDialog implements UpdateProgressPresenter {

    private DialogUpdateBinding binding;
    private UpdateListener listener;
    private String title;
    private String desc;
    private boolean downloading;
    private int progress;

    public static UpdateDialog create() {
        return new UpdateDialog();
    }

    public UpdateDialog title(String title) {
        this.title = title;
        return this;
    }

    public UpdateDialog desc(String desc) {
        this.desc = desc;
        return this;
    }

    public UpdateDialog listener(UpdateListener listener) {
        this.listener = listener;
        return this;
    }

    public UpdateDialog show(FragmentActivity activity) {
        show(activity.getSupportFragmentManager(), null);
        return this;
    }

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state != null) {
            title = state.getString("update_title");
            desc = state.getString("update_desc");
            downloading = state.getBoolean("update_downloading");
            progress = state.getInt("update_progress");
        }
        if (listener == null) listener = Updater.create();
        setCancelable(true);
        Updater.create().state().observe(this, stateValue -> {
            if (stateValue.ready()) { dismissAllowingStateLoss(); return; }
            if (stateValue.downloading()) setProgress(stateValue.progress());
            else setDownloading(false);
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("update_title", title);
        state.putString("update_desc", desc);
        state.putBoolean("update_downloading", downloading);
        state.putInt("update_progress", progress);
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogUpdateBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return builder().setTitle(title).setView(getBinding().getRoot()).setPositiveButton(R.string.update_confirm, null).setNegativeButton(R.string.dialog_negative, null).setCancelable(true);
    }

    @Override
    protected void initView() {
        binding.desc.setText(desc);
        binding.descScroll.post(() -> {
            if (binding == null) return;
            int max = Math.round(240 * getResources().getDisplayMetrics().density);
            if (binding.descScroll.getHeight() <= max) return;
            ViewGroup.LayoutParams params = binding.descScroll.getLayoutParams();
            params.height = max;
            binding.descScroll.setLayoutParams(params);
        });
        applyState();
    }

    @Override
    public void onStart() {
        super.onStart();
        Updater.create().registerDialog(this);
        AlertDialog dialog = (AlertDialog) getDialog();
        if (dialog == null) return;
        dialog.setCanceledOnTouchOutside(true);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(view -> listener.onCancel(view));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> listener.onConfirm(view));
        applyState();
    }

    public void setDownloading(boolean downloading) {
        this.downloading = downloading;
        applyState();
    }

    public void setProgress(int progress) {
        this.progress = progress < 0 ? -1 : Math.min(100, progress);
        downloading = true;
        applyState();
    }

    private void applyState() {
        if (binding != null) {
            binding.downloadProgress.setVisibility(downloading ? View.VISIBLE : View.GONE);
            binding.progress.setIndeterminate(progress < 0);
            binding.progress.setProgress(Math.max(0, progress));
            binding.percentage.setVisibility(progress < 0 ? View.GONE : View.VISIBLE);
            binding.percentage.setText(getString(R.string.phone_update_download_progress, Math.max(0, progress)));
        }
        AlertDialog dialog = (AlertDialog) getDialog();
        if (dialog == null) return;
        if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(downloading ? View.GONE : View.VISIBLE);
        if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(downloading ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
