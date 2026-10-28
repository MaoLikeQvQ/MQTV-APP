package com.fongmi.android.tv.ui.dialog;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.impl.UpdateListener;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** React renders the prompt; the native updater remains responsible for all update operations. */
public final class ReactUpdateDialog extends DialogFragment implements UpdateProgressPresenter {
    private static final String TAG = "ReactUpdateDialog";
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String PAGE = ORIGIN + "/webui/index.html?nativeUpdate=1";
    private static final long LOAD_TIMEOUT_MS = 15000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean confirmSent = new AtomicBoolean();
    private final AtomicBoolean cancelSent = new AtomicBoolean();
    private String currentVersion = "";
    private String targetVersion = "";
    private String notes = "";
    private volatile boolean downloading;
    private volatile int progress;
    private boolean ready;
    private boolean closed;
    private boolean fallbackDelivered;
    private WebView view;
    private UpdateListener listener;
    private Runnable fallback;

    public static ReactUpdateDialog create() { return new ReactUpdateDialog(); }

    public ReactUpdateDialog versions(String currentVersion, String targetVersion) {
        this.currentVersion = currentVersion == null ? "" : currentVersion;
        this.targetVersion = targetVersion == null ? "" : targetVersion;
        return this;
    }

    public ReactUpdateDialog notes(String notes) {
        this.notes = notes == null ? "" : notes;
        return this;
    }

    public ReactUpdateDialog initialState(Updater.State state) {
        if (state != null) {
            downloading = state.downloading();
            progress = state.progress();
        }
        return this;
    }

    public ReactUpdateDialog listener(UpdateListener listener) {
        this.listener = listener;
        return this;
    }

    public ReactUpdateDialog fallback(Runnable fallback) {
        this.fallback = fallback;
        return this;
    }

    public ReactUpdateDialog show(FragmentActivity activity) {
        show(activity.getSupportFragmentManager(), TAG);
        return this;
    }

    public static boolean hasBundle(Activity activity) {
        try (var ignored = activity.getAssets().open("webui/index.html")) {
            return true;
        } catch (IOException absent) {
            return false;
        }
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state != null) {
            currentVersion = state.getString("update_current", currentVersion);
            targetVersion = state.getString("update_target", targetVersion);
            notes = state.getString("update_notes", notes);
            downloading = state.getBoolean("update_downloading", downloading);
            progress = state.getInt("update_progress", progress);
        }
        if (listener == null) listener = Updater.create();
        if (listener == Updater.create()) Updater.create().state().observe(this, value -> {
            if (value.ready()) dismissAllowingStateLoss();
            else {
                downloading = value.downloading();
                progress = value.progress();
                publishState();
            }
        });
        setCancelable(true);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("update_current", currentVersion);
        state.putString("update_target", targetVersion);
        state.putString("update_notes", notes);
        state.putBoolean("update_downloading", downloading);
        state.putInt("update_progress", progress);
    }

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog dialog = new Dialog(requireActivity());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        try {
            view = createWebView();
            dialog.setContentView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot initialize update WebView", error);
            dialog.setContentView(new FrameLayout(requireContext()));
            fail("Update WebView initialization failed");
        }
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }

    @Override public void onStart() {
        super.onStart();
        if (listener == Updater.create()) Updater.create().registerDialog(this);
        Dialog dialog = getDialog();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0f);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        handler.postDelayed(() -> { if (!ready && !closed) fail("React update page did not become ready"); }, LOAD_TIMEOUT_MS);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView createWebView() {
        WebView webView = new WebView(requireContext());
        view = webView;
        android.content.res.AssetManager assets = requireContext().getAssets();
        webView.setBackgroundColor(Color.TRANSPARENT);
        webView.setVisibility(View.INVISIBLE);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setDomStorageEnabled(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webView.addJavascriptInterface(new Commands(), "NativeUpdatePrompt");
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView current, WebResourceRequest request) {
                return true;
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView current, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if (!"https".equals(uri.getScheme()) || !"appassets.androidplatform.net".equals(uri.getHost())
                        || uri.getPort() != -1 || path == null || !path.startsWith("/webui/")
                        || path.contains("..") || path.contains("\\") || !"GET".equals(request.getMethod())) return blocked();
                String mime = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "text/javascript"
                        : path.endsWith(".css") ? "text/css" : path.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream";
                try {
                    return new WebResourceResponse(mime, "UTF-8", 200, "OK", Map.of(
                            "Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; frame-src 'none'; connect-src 'none'; base-uri 'none'"),
                            assets.open(path.substring(1)));
                } catch (IOException missing) {
                    return blocked();
                }
            }

            @Override public void onPageFinished(WebView current, String url) {
                if (!PAGE.equals(url)) fail("Unexpected update page URL");
            }

            @Override public void onReceivedError(WebView current, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) fail("Local update page failed to load");
            }

            @Override public void onReceivedHttpError(WebView current, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) fail("Local update page returned HTTP " + response.getStatusCode());
            }

            @Override public void onReceivedSslError(WebView current, SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                fail("Local update page TLS validation failed");
            }

            @Override public boolean onRenderProcessGone(WebView current, android.webkit.RenderProcessGoneDetail detail) {
                fail("Update page renderer stopped");
                return true;
            }
        });
        webView.loadUrl(PAGE);
        return webView;
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", Map.of(), new ByteArrayInputStream(new byte[0]));
    }

    private boolean isLocalPage() {
        return view != null && PAGE.equals(view.getUrl());
    }

    private final class Commands {
        @JavascriptInterface public String getState() {
            try {
                JSONObject json = new JSONObject();
                json.put("currentVersion", currentVersion);
                json.put("targetVersion", targetVersion);
                json.put("notes", notes);
                json.put("downloading", downloading);
                json.put("progress", progress);
                return json.toString();
            } catch (JSONException error) {
                return "{}";
            }
        }

        @JavascriptInterface public void ready() {
            handler.post(() -> {
                if (closed || !isLocalPage()) return;
                if (ready) return;
                ready = true;
                handler.removeCallbacksAndMessages(null);
                if (view != null) view.setVisibility(View.VISIBLE);
                publishState();
            });
        }

        @JavascriptInterface public void postMessage(String action) {
            if (action == null || action.length() > 16) return;
            handler.post(() -> {
                if (closed || !ready || !isLocalPage()) return;
                if ("confirm".equals(action)) {
                    if (confirmSent.compareAndSet(false, true) && listener != null) listener.onConfirm(view);
                } else if ("dismiss".equals(action)) {
                    dismissAllowingStateLoss();
                } else if ("cancel".equals(action)) {
                    sendCancel();
                }
            });
        }
    }

    private void sendCancel() {
        if (closed || !cancelSent.compareAndSet(false, true)) return;
        if (listener != null) listener.onCancel(view);
    }

    @Override public void setProgress(int progress) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(() -> setProgress(progress));
            return;
        }
        this.progress = progress < 0 ? -1 : Math.min(100, progress);
        downloading = true;
        publishState();
    }

    public boolean isReady() { return ready && !closed; }

    private void publishState() {
        if (!ready || closed || view == null || !isLocalPage()) return;
        try {
            JSONObject state = new JSONObject();
            state.put("currentVersion", currentVersion);
            state.put("targetVersion", targetVersion);
            state.put("notes", notes);
            state.put("downloading", downloading);
            state.put("progress", progress);
            view.evaluateJavascript("window.dispatchEvent(new CustomEvent('native-update-state',{detail:" + state + "}))", null);
        } catch (JSONException error) {
            Log.w(TAG, "Cannot serialize update state", error);
        }
    }

    private void fail(String reason) {
        handler.post(() -> {
            if (closed || fallbackDelivered) return;
            fallbackDelivered = true;
            Log.w(TAG, reason);
            FragmentActivity hostActivity = getActivity();
            handler.removeCallbacksAndMessages(null);
            closeWebView();
            if (isAdded() && !getParentFragmentManager().isStateSaved()) dismissNow();
            else dismissAllowingStateLoss();
            if (fallback != null) fallback.run();
            else Updater.create().showNativeFallback(hostActivity);
        });
    }

    private void closeWebView() {
        if (closed) return;
        closed = true;
        ready = false;
        handler.removeCallbacksAndMessages(null);
        WebView current = view;
        view = null;
        if (current == null) return;
        current.removeJavascriptInterface("NativeUpdatePrompt");
        current.stopLoading();
        current.setWebViewClient(null);
        if (current.getParent() instanceof ViewGroup parent) parent.removeView(current);
        current.destroy();
    }

    @Override public void onCancel(@NonNull android.content.DialogInterface dialog) {
        super.onCancel(dialog);
    }

    @Override public void onDestroyView() {
        closeWebView();
        super.onDestroyView();
    }
}
