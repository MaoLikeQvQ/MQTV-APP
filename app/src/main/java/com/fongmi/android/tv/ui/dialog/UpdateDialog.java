package com.fongmi.android.tv.ui.dialog;

import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.databinding.DialogUpdateBinding;
import com.fongmi.android.tv.utils.Util;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** The updater owns the download. Back and Close only dismiss this prompt. */
public final class UpdateDialog extends BaseAlertDialog {

    private DialogUpdateBinding binding;

    public static UpdateDialog show(FragmentActivity activity, String version, String notes) {
        Bundle args = new Bundle();
        args.putString("version", version);
        args.putString("notes", notes);
        UpdateDialog dialog = new UpdateDialog();
        dialog.setArguments(args);
        dialog.show(activity.getSupportFragmentManager(), "app-update");
        return dialog;
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogUpdateBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return builder().setView(getBinding().getRoot())
                .setPositiveButton(R.string.update_confirm, null)
                .setNegativeButton(R.string.update_later, null);
    }

    @Override
    protected void initView() {
        Bundle args = requireArguments();
        binding.version.setText(getString(R.string.update_version, args.getString("version")));
        binding.currentVersion.setText(getString(R.string.update_current_version, BuildConfig.VERSION_NAME));
        String notes = args.getString("notes", "").trim();
        binding.desc.setText(notes.isEmpty() ? getString(R.string.update_no_notes) : notes);
        binding.close.setOnClickListener(view -> dismiss());
        Updater.create().state().observe(this, this::render);
    }

    @Override
    public void onStart() {
        super.onStart();
        Updater updater = Updater.create();
        updater.registerDialog(this);
        AlertDialog dialog = (AlertDialog) requireDialog();
        // A positive click starts the transfer without dismissing the progress view.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(updater::onConfirm);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(updater::onCancel);
        if (Util.isLeanback()) dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    private void render(Updater.State state) {
        if (state.ready()) {
            dismissAllowingStateLoss();
            return;
        }
        if (binding == null) return;
        AlertDialog dialog = (AlertDialog) requireDialog();
        boolean downloading = state.downloading();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(downloading ? View.GONE : View.VISIBLE);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(downloading ? View.GONE : View.VISIBLE);
        if (downloading && binding.downloadProgress.getVisibility() != View.VISIBLE && Util.isLeanback()) {
            binding.close.requestFocus();
        }
        binding.downloadProgress.setVisibility(downloading ? View.VISIBLE : View.GONE);
        if (!downloading) return;
        int progress = Math.min(100, state.progress());
        binding.progress.setIndeterminate(progress < 0);
        binding.percentage.setVisibility(progress < 0 ? View.GONE : View.VISIBLE);
        if (progress >= 0) {
            binding.progress.setProgress(progress);
            binding.percentage.setText(getString(R.string.update_percent, progress));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
