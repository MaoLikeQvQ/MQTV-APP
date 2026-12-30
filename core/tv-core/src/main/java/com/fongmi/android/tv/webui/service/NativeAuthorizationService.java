package com.fongmi.android.tv.webui.service;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.QuarkLogin;
import com.fongmi.android.tv.api.UcLogin;
import com.fongmi.android.tv.api.config.UcAuthorization;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.tv.core.TvCore;
import org.json.JSONObject;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 页面仅接触账号元信息、二维码图片和随机会话 ID；关闭页面取消未完成扫码。 */
final class NativeAuthorizationService implements AutoCloseable {
    private static final class Login {
        final String id = UUID.randomUUID().toString();
        final String provider;
        final QuarkLogin quark;
        final UcLogin uc;
        Login(String provider) {
            this.provider = provider;
            quark = "quark".equals(provider) ? new QuarkLogin() : null;
            uc = "uc".equals(provider) ? new UcLogin() : null;
        }
        void create() throws Exception { if (quark != null) quark.create(); else uc.create(); }
        boolean poll() throws Exception { return quark != null ? quark.poll() : uc.poll(); }
        void cancel() { if (quark != null) quark.cancel(); else uc.cancel(); }
        long expires() { return quark != null ? quark.expires : uc.expires; }
        String scanUrl() { return quark != null ? quark.scanUrl : uc.scanUrl; }

        // Only use the login URL created by the native provider. Never fall back to a generic browser.
        Intent intent() {
            return new Intent(Intent.ACTION_VIEW, Uri.parse(scanUrl()))
                    .setPackage(quark != null ? "com.quark.browser" : "com.UCMobile")
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        }

        boolean canOpen() {
            if (!"mobile".equals(TvCore.options().flavor()) || scanUrl() == null) return false;
            Intent probe = intent();
            probe.setData(probe.getData().buildUpon().clearQuery().build());
            try {
                return probe.resolveActivity(App.get().getPackageManager()) != null;
            } catch (SecurityException unavailable) {
                return false;
            }
        }
    }
    private final ConcurrentHashMap<String, Login> logins = new ConcurrentHashMap<>();
    private volatile boolean closed;

    JSONObject open(Activity activity, JSONObject params) throws Exception {
        Login login = logins.get(params.optString("id"));
        if (closed || login == null || !login.provider.equals(params.optString("provider", "quark"))
                || System.currentTimeMillis() >= login.expires())
            throw new IllegalArgumentException("二维码会话已结束，请重新生成");
        try {
            if (!login.canOpen() || logins.get(login.id) != login) return new JSONObject().put("handled", false);
            activity.startActivity(login.intent());
            return new JSONObject().put("handled", true);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return new JSONObject().put("handled", false);
        }
    }

    JSONObject execute(String action, JSONObject params) throws Exception {
        if (closed) throw new IOException("授权页面已关闭");
        String provider = params.optString("provider", "quark");
        if (!"quark".equals(provider) && !"uc".equals(provider)) throw new IllegalArgumentException("不支持的网盘授权类型");
        switch (action) {
            case "authorization.get": return metadata(provider);
            case "authorization.refresh":
                return "uc".equals(provider) ? UcAuthorization.get().refresh() : QuarkAuthorization.get().refresh();
            case "authorization.code":
                if ("uc".equals(provider)) UcAuthorization.get().redeem(params.optString("code"));
                else QuarkAuthorization.get().redeem(params.optString("code"));
                return metadata(provider);
            case "authorization.qr.create": {
                // Install before network I/O so close() can cancel in-flight creation.
                for (Login previous : logins.values()) previous.cancel();
                logins.clear();
                Login login = new Login(provider);
                synchronized (this) {
                    if (closed) throw new IOException("授权页面已关闭");
                    logins.put(login.id, login);
                }
                try { login.create(); }
                catch (Exception e) { logins.remove(login.id);login.cancel();throw e; }
                if (closed || logins.get(login.id) != login) { login.cancel();throw new IOException("授权已取消"); }
                return new JSONObject().put("id", login.id).put("qr", qr(login.scanUrl()))
                        .put("openAvailable", login.canOpen());
            }
            case "authorization.qr.poll": {
                Login login = logins.get(params.optString("id"));
                if (login == null || !provider.equals(login.provider)) throw new IOException("二维码会话已结束，请重新生成");
                if (System.currentTimeMillis() >= login.expires()) {
                    logins.remove(login.id);login.cancel();
                    return new JSONObject().put("state", "expired");
                }
                boolean verified = login.poll();
                if (verified) logins.remove(login.id);
                return new JSONObject().put("state", verified ? "verified" : "waiting");
            }
            case "authorization.qr.cancel": {
                Login login = logins.get(params.optString("id"));
                if (login != null && provider.equals(login.provider) && logins.remove(login.id, login)) login.cancel();
                return new JSONObject().put("cancelled", true);
            }
            default: throw new IllegalArgumentException("不支持的授权操作");
        }
    }

    private static JSONObject metadata(String provider) throws IOException {
        return "uc".equals(provider) ? UcAuthorization.get().metadata() : QuarkAuthorization.get().metadata();
    }

    private static String qr(String url) throws Exception {
        var matrix = new com.google.zxing.MultiFormatWriter().encode(url, com.google.zxing.BarcodeFormat.QR_CODE, 660, 660);
        var bitmap = android.graphics.Bitmap.createBitmap(660, 660, android.graphics.Bitmap.Config.RGB_565);
        try (var bytes = new java.io.ByteArrayOutputStream()) {
            for (int y = 0; y < 660; y++) for (int x = 0; x < 660; x++) bitmap.setPixel(x, y, matrix.get(x, y) ? android.graphics.Color.BLACK : android.graphics.Color.WHITE);
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes);
            return "data:image/png;base64," + android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP);
        } finally { bitmap.recycle(); }
    }

    @Override public synchronized void close() {
        closed = true;
        logins.values().forEach(login -> login.cancel());logins.clear();
    }
}
