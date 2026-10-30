package com.fongmi.android.tv.api;

import com.fongmi.android.tv.api.config.QuarkAuthorization;
import org.json.JSONObject;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** A personal QR session. Uses verified TLS and never the shared managed-cookie client. */
public final class QuarkLogin {
    private final OkHttpClient client = new OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).followRedirects(false).build();
    private final LinkedHashMap<String, String> cookies = new LinkedHashMap<>();
    private volatile Call active;
    private volatile boolean cancelled;
    private String token;
    public String scanUrl;
    public long expires;

    private JSONObject request(String url) throws Exception {
        if (cancelled) throw new IOException("授权已取消");
        Request.Builder builder = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/138.0.0.0 Safari/537.36")
                .header("Referer", "https://pan.quark.cn/");
        StringBuilder cookie = new StringBuilder();
        cookies.forEach((key, value) -> cookie.append(key).append('=').append(value).append("; "));
        if (cookie.length() > 0) builder.header("Cookie", cookie.toString());
        active = client.newCall(builder.build());
        if (cancelled) { active.cancel(); throw new IOException("授权已取消"); }
        try (var response = active.execute()) {
            if (!response.isSuccessful()) throw new IOException("夸克请求失败（HTTP " + response.code() + "）");
            for (String item : response.headers("Set-Cookie")) {
                String pair = item.split(";", 2)[0]; int index = pair.indexOf('=');
                if (index > 0) cookies.put(pair.substring(0, index).trim(), pair.substring(index + 1).trim());
            }
            return new JSONObject(response.body().string());
        } finally { active = null; }
    }

    public void create() throws Exception {
        JSONObject result = request("https://uop.quark.cn/cas/ajax/getTokenForQrcodeLogin?client_id=532&v=1.2&request_id=" + UUID.randomUUID());
        token = result.getJSONObject("data").getJSONObject("members").getString("token");
        scanUrl = HttpUrl.get("https://su.quark.cn/4_eMHBJ").newBuilder().addQueryParameter("token", token).addQueryParameter("client_id", "532")
                .addQueryParameter("ssb", "weblogin").addQueryParameter("uc_param_str", "")
                .addQueryParameter("uc_biz_str", "S:custom|OPT:SAREA@0|OPT:IMMERSIVE@1|OPT:BACK_BTN_STYLE@0").build().toString();
        expires = System.currentTimeMillis() + 180000;
    }

    public boolean poll() throws Exception {
        if (System.currentTimeMillis() >= expires) throw new IOException("二维码已过期，请重新授权");
        String url = HttpUrl.get("https://uop.quark.cn/cas/ajax/getServiceTicketByQrcodeToken").newBuilder()
                .addQueryParameter("client_id", "532").addQueryParameter("v", "1.2").addQueryParameter("token", token)
                .addQueryParameter("request_id", UUID.randomUUID().toString()).build().toString();
        JSONObject result = request(url);
        JSONObject data = result.optJSONObject("data");
        JSONObject members = data == null ? null : data.optJSONObject("members");
        String ticket = members == null ? "" : members.optString("service_ticket");
        if (ticket.isEmpty()) {
            if (result.optInt("status") == 50004001) return false;
            throw new IOException("夸克授权查询失败，请重新授权");
        }
        JSONObject account = request(HttpUrl.get("https://pan.quark.cn/account/info").newBuilder().addQueryParameter("st", ticket).addQueryParameter("lw", "scan").build().toString());
        if (!account.optBoolean("success")) throw new IOException("夸克授权凭证交换失败");
        JSONObject check = request("https://pan.quark.cn/account/info?fr=pc&platform=pc");
        JSONObject identity = check.optJSONObject("data");
        if (!check.optBoolean("success") || identity == null || identity.optString("nickname").trim().isEmpty()) throw new IOException("夸克账号验证失败");
        StringBuilder cookie = new StringBuilder();
        cookies.forEach((key, value) -> cookie.append(key).append('=').append(value).append("; "));
        synchronized (this) {
            if (cancelled) throw new IOException("授权已取消");
            QuarkAuthorization.get().personal(cookie.toString(), "personal-" + identity.optString("uid", UUID.randomUUID().toString()), identity.optString("nickname"));
        }
        return true;
    }

    public synchronized void cancel() { cancelled = true; Call call = active; if (call != null) call.cancel(); }
}
