package com.fongmi.android.tv.ui.dialog;

import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.databinding.DialogUpdateBinding;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.update.UpdateService;
import com.fongmi.android.tv.update.UpdateStatus;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.regex.Pattern;

/** The updater owns the download. Back and Close only dismiss this prompt. */
public final class UpdateDialog extends BaseAlertDialog {

    private static final String[] ROUTES = {"GitHub 直连", "gh-proxy.com", "ghproxy.net"};
    private static final int DEFAULT_ROUTE = 1; // gh-proxy.com
    private static final Pattern HAN = Pattern.compile("[\u3400-\u4DBF\u4E00-\u9FFF]");
    private int route = DEFAULT_ROUTE;
    private DialogUpdateBinding binding;

    public static String downloadUrl(DialogFragment prompt, String url) {
        if (!UpdateService.githubEnabled()) return url;
        int selected = prompt instanceof UpdateDialog dialog ? dialog.route : DEFAULT_ROUTE;
        return selected == 0 ? url : "https://" + ROUTES[selected] + "/" + url;
    }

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
        StringBuilder notes = new StringBuilder();
        for (String line : args.getString("notes", "").split("\\r?\\n")) {
            if (HAN.matcher(line).find()) notes.append(line).append('\n');
        }
        binding.desc.setText(notes.length() == 0 ? getString(R.string.update_no_notes) : notes.toString().trim());
        if (UpdateService.githubEnabled()) {
            binding.route.setText("下载线路 · " + ROUTES[route]);
            binding.route.setOnClickListener(view -> builder().setTitle("选择下载线路")
                    .setSingleChoiceItems(ROUTES, route, (picker, index) -> {
                        route = index;
                        binding.route.setText("下载线路 · " + ROUTES[route]);
                        picker.dismiss();
                    }).show());
        }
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

    private void render(UpdateStatus.State state) {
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
        binding.route.setVisibility(!downloading && UpdateService.githubEnabled() ? View.VISIBLE : View.GONE);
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
