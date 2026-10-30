package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.api.QuarkLogin;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import org.json.JSONObject;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 页面仅接触账号元信息、二维码地址和随机会话 ID；关闭页面取消未完成扫码。 */
final class NativeAuthorizationService implements AutoCloseable {
    private record Login(String id, QuarkLogin request) { }
    private final ConcurrentHashMap<String, Login> logins = new ConcurrentHashMap<>();
    private volatile boolean closed;

    JSONObject execute(String action, JSONObject params) throws Exception {
        if (!"mobile".equals(BuildConfig.FLAVOR)) throw new IOException("当前设备暂不支持夸克授权管理");
        if (closed) throw new IOException("授权页面已关闭");
        switch (action) {
            case "authorization.get": return QuarkAuthorization.get().metadata();
            case "authorization.code":
                QuarkAuthorization.get().redeem(params.optString("code"));
                return QuarkAuthorization.get().metadata();
            case "authorization.qr.create": {
                // Install before network I/O so close() can cancel in-flight creation.
                for (Login previous : logins.values()) previous.request().cancel();
                logins.clear();
                Login login = new Login(UUID.randomUUID().toString(), new QuarkLogin());
                synchronized (this) {
                    if (closed) throw new IOException("授权页面已关闭");
                    logins.put(login.id(), login);
                }
                try { login.request().create(); }
                catch (Exception e) { logins.remove(login.id());login.request().cancel();throw e; }
                if (closed || logins.get(login.id()) != login) { login.request().cancel();throw new IOException("授权已取消"); }
                return new JSONObject().put("id", login.id()).put("qr", qr(login.request().scanUrl));
            }
            case "authorization.qr.poll": {
                Login login = logins.get(params.optString("id"));
                if (login == null) throw new IOException("二维码会话已结束，请重新生成");
                if (System.currentTimeMillis() >= login.request().expires) {
                    logins.remove(login.id());login.request().cancel();
                    return new JSONObject().put("state", "expired");
                }
                boolean verified = login.request().poll();
                if (verified) logins.remove(login.id());
                return new JSONObject().put("state", verified ? "verified" : "waiting");
            }
            case "authorization.qr.cancel": {
                Login login = logins.remove(params.optString("id"));
                if (login != null) login.request().cancel();
                return new JSONObject().put("cancelled", true);
            }
            default: throw new IllegalArgumentException("不支持的授权操作");
        }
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
        logins.values().forEach(login -> login.request().cancel());logins.clear();
    }
}
