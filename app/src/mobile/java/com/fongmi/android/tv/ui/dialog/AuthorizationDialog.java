package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import com.fongmi.android.tv.api.QuarkLogin;
import com.fongmi.android.tv.api.UcLogin;
import com.fongmi.android.tv.api.config.UcAuthorization;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import java.util.concurrent.Future;

/** Owns its requests and polling; dismissing the screen stops a pending login. */
public final class AuthorizationDialog extends DialogFragment {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final class Login {
        final QuarkLogin quark;
        final UcLogin uc;
        Login(boolean useUc) { quark = useUc ? null : new QuarkLogin(); uc = useUc ? new UcLogin() : null; }
        void create() throws Exception { if (quark != null) quark.create(); else uc.create(); }
        boolean poll() throws Exception { return quark != null ? quark.poll() : uc.poll(); }
        void cancel() { if (quark != null) quark.cancel(); else uc.cancel(); }
        String scanUrl() { return quark != null ? quark.scanUrl : uc.scanUrl; }
    }
    private Login login;
    private boolean useUc;
    private String name() { return useUc ? "UC" : "夸克"; }
    private Future<?> pending;
    private TextView status;
    private Button verify, quark, refreshAuthorization;
    private ImageView qr;
    private android.widget.Spinner provider;
    private boolean closed;
    private boolean working;
    private int generation;

    private TextView text(LinearLayout parent, String value) {
        TextView view = new TextView(requireContext()); view.setText(value); view.setTextSize(16);
        view.setPadding(0, 20, 0, 12); parent.addView(view); return view;
    }
    private Button button(LinearLayout parent, String value) {
        Button view = new Button(requireContext()); view.setText(value); parent.addView(view); return view;
    }
    @NonNull @Override public Dialog onCreateDialog(Bundle state) {
        closed = false;
        LinearLayout content = new LinearLayout(requireContext()); content.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density); content.setPadding(pad, 0, pad, pad);
        text(content, "授权网盘");
        provider = new android.widget.Spinner(requireContext());
        provider.setAdapter(new android.widget.ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, new String[]{"K-K授权", "U-C授权"}));
        provider.setContentDescription("授权网盘"); content.addView(provider);
        text(content, "内测授权码");
        EditText code = new EditText(requireContext()); code.setHint("请输入内测授权验证码"); code.setSingleLine(true);
        code.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setSaveEnabled(false); content.addView(code);
        verify = button(content, "验证");
        status = text(content, "");
        refreshAuthorization = button(content, "刷新后台授权");
        refreshAuthorization.setOnClickListener(v -> refreshManagedAuthorization());
        quark = button(content, "K-K授权");
        qr = new ImageView(requireContext());
        int size = (int) (220 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size); params.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        content.addView(qr, params); qr.setVisibility(View.GONE); qr.setContentDescription("夸克授权二维码");
        provider.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                cancelLogin(); useUc = position == 1; busy(false); refresh();
            }
            public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        refresh();
        verify.setOnClickListener(v -> {
            String value = code.getText().toString().trim();
            if (value.isEmpty()) { code.setError("请输入内测授权码"); return; }
            cancelLogin(); busy(true); status.setText("正在验证…");
            int round = generation;
            pending = Task.submit(() -> {
                try { if (useUc) UcAuthorization.get().redeem(value); else QuarkAuthorization.get().redeem(value); handler.post(() -> { if (!closed && round == generation) { code.setText(""); busy(false); refresh(); status.setText("内测码验证成功 · 已授权"); } }); }
                catch (Exception error) { fail(error, round); }
            });
        });
        quark.setOnClickListener(v -> startLogin());
        android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext()); scroll.addView(content);
        return new MaterialAlertDialogBuilder(requireContext()).setTitle("授权管理").setView(scroll).setNegativeButton("关闭", null).create();
    }
    private void refreshManagedAuthorization() {
        if (working || closed) return;
        cancelLogin(); busy(true); status.setText("正在刷新后台授权…");
        boolean selectedUc = useUc;
        int round = generation;
        pending = Task.submit(() -> {
            try {
                var result = selectedUc ? UcAuthorization.get().refresh() : QuarkAuthorization.get().refresh();
                handler.post(() -> {
                    if (closed || generation != round) return;
                    busy(false); refresh();
                    status.setText(result.optBoolean("local") ? "个人扫码授权已保留" : "后台授权已刷新");
                });
            } catch (Exception error) { fail(error, round); }
        });
    }
    private void refresh() {
        boolean valid = false;
        try { valid = useUc ? UcAuthorization.get().authorized() : QuarkAuthorization.get().authorized(); } catch (Exception ignored) { }
        status.setText(valid ? "已授权" : "未授权");
        quark.setText((valid ? "更新" : "") + (useUc ? "U-C授权" : "K-K授权"));
        qr.setContentDescription(name() + "授权二维码");
    }
    private void busy(boolean value) { working = value; verify.setEnabled(!value); quark.setEnabled(!value); provider.setEnabled(!value); refreshAuthorization.setEnabled(!value); }
    private void cancelLogin() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (login != null) login.cancel();
        if (pending != null) pending.cancel(true);
        qr.setVisibility(View.GONE);
    }
    private void startLogin() {
        cancelLogin(); login = new Login(useUc); Login attempt = login;
        int round = generation;
        busy(true); status.setText("正在生成授权二维码…");
        pending = Task.submit(() -> {
            try {
                attempt.create();
                var matrix = new MultiFormatWriter().encode(attempt.scanUrl(), BarcodeFormat.QR_CODE, 660, 660);
                Bitmap bitmap = Bitmap.createBitmap(660, 660, Bitmap.Config.RGB_565);
                for (int y = 0; y < 660; y++) for (int x = 0; x < 660; x++) bitmap.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
                handler.post(() -> {
                    if (closed || login != attempt) return;
                    qr.setImageBitmap(bitmap); qr.setVisibility(View.VISIBLE);
                    status.setText("");
                    quark.setEnabled(true); quark.setText("重新生成二维码");
                    poll(attempt);
                });
            } catch (Exception error) { fail(error, round); }
        });
    }
    private void poll(Login attempt) {
        int round = generation;
        handler.postDelayed(() -> {
            if (closed || login != attempt) return;
            pending = Task.submit(() -> {
                try {
                    boolean verified = attempt.poll();
                    handler.post(() -> {
                        if (closed || login != attempt) return;
                        if (verified) { cancelLogin(); busy(false); refresh(); } else poll(attempt);
                    });
                } catch (Exception error) { fail(error, round); }
            });
        }, 3000);
    }
    private void fail(Exception error, int round) {
        String message = error instanceof java.io.IOException ? error.getMessage() : "授权失败，请重试";
        // Only our fixed messages are shown; network exceptions may contain URLs.
        if (message == null || !(message.startsWith("夸克") || message.startsWith("UC") || message.startsWith("二维码") || message.startsWith("内测") || message.startsWith("未配置") || message.startsWith("后台") || message.startsWith("无法") || message.startsWith("请先验证"))) message = "授权请求失败，请重试";
        String display = message;
        handler.post(() -> { if (!closed && generation == round) { busy(false); status.setText(display); } });
    }
    @Override public void onDestroyView() { closed = true; cancelLogin(); super.onDestroyView(); }
}
