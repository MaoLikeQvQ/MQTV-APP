package com.fongmi.android.tv.api;

import com.fongmi.android.tv.api.config.UcAuthorization;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import org.json.JSONObject;

/** UC CAS扫码会话；凭据只在原生层交换，验证网盘身份后才替换旧授权。 */
public final class UcLogin {
    interface AccountSaver { void save(String cookie, String account, String name) throws Exception; }
    private final OkHttpClient client;
    private final AccountSaver saver;
    private final LinkedHashMap<String, String> cookies = new LinkedHashMap<>();
    private volatile Call active;
    private volatile boolean cancelled;
    private String token;
    public String scanUrl;
    public long expires;

    public UcLogin() {
        this(new OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).followRedirects(false).build(),
                (cookie, account, name) -> UcAuthorization.get().personal(cookie, account, name));
    }

    UcLogin(OkHttpClient client, AccountSaver saver) { this.client = client; this.saver = saver; }

    private JSONObject request(String url) throws Exception { return request(url, null); }

    private JSONObject request(String url, FormBody form) throws Exception {
        if (cancelled) throw new IOException("授权已取消");
        Request.Builder builder = new Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                .header("Referer", "https://drive.uc.cn/").header("Origin", "https://drive.uc.cn");
        if (form != null) builder.post(form);
        if (!cookies.isEmpty()) builder.header("Cookie", cookie());
        Call call = client.newCall(builder.build());
        active = call;
        if (cancelled) { call.cancel(); throw new IOException("授权已取消"); }
        try (var response = call.execute()) {
            if (!response.isSuccessful()) throw new IOException("UC请求失败（HTTP " + response.code() + "）");
            for (String item : response.headers("Set-Cookie")) {
                String pair = item.split(";", 2)[0]; int index = pair.indexOf('=');
                if (index > 0) cookies.put(pair.substring(0, index).trim(), pair.substring(index + 1).trim());
            }
            if (response.body() == null) throw new IOException("UC授权响应为空");
            return new JSONObject(response.body().string());
        } finally { active = null; }
    }

    private String cookie() {
        StringBuilder value = new StringBuilder();
        cookies.forEach((key, item) -> value.append(key).append('=').append(item).append("; "));
        return value.toString();
    }

    /** UC官方扫码CAS使用381客户端及表单POST，request_id为当前毫秒时间。 */
    private JSONObject casRequest(String action, String qrToken) throws Exception {
        FormBody.Builder form = new FormBody.Builder().add("client_id", "381").add("v", "1.2")
                .add("request_id", Long.toString(System.currentTimeMillis()));
        if (qrToken != null) form.add("token", qrToken);
        return request("https://api.open.uc.cn/cas/ajax/" + action, form.build());
    }

    public void create() throws Exception {
        JSONObject result = casRequest("getTokenForQrcodeLogin", null);
        JSONObject data = result.optJSONObject("data");
        JSONObject members = data == null ? null : data.optJSONObject("members");
        token = members == null ? "" : members.optString("token");
        if (result.optInt("status") != 2000000 || token.isEmpty()) throw new IOException("UC二维码创建失败，请重试");
        scanUrl = HttpUrl.get("https://su.uc.cn/1_n0ZCv").newBuilder()
                .addQueryParameter("uc_param_str", "dsdnfrpfbivesscpgimibtbmnijblauputogpintnwktprchmt")
                .addQueryParameter("token", token).addQueryParameter("client_id", "381")
                .addQueryParameter("uc_biz_str", "S:custom|C:titlebar_fix").build().toString();
        expires = System.currentTimeMillis() + 180000;
    }

    public boolean poll() throws Exception {
        if (token == null || System.currentTimeMillis() >= expires) throw new IOException("二维码已过期，请重新授权");
        JSONObject result = casRequest("getServiceTicketByQrcodeToken", token);
        int status = result.optInt("status");
        if (status == 50004001) return false;
        if (status == 50004002 || status == 50004003) throw new IOException("二维码已过期，请重新授权");
        JSONObject data = result.optJSONObject("data");
        JSONObject members = data == null ? null : data.optJSONObject("members");
        String ticket = members == null ? "" : members.optString("service_ticket");
        if (status != 2000000 || ticket.isEmpty()) throw new IOException("UC授权查询失败，请重新授权");
        JSONObject exchanged = request(HttpUrl.get("https://drive.uc.cn/account/info").newBuilder().addQueryParameter("st", ticket).build().toString());
        if (!exchanged.optBoolean("success")) throw new IOException("UC授权凭证交换失败");
        JSONObject profile = request("https://drive.uc.cn/account/info?fr=pc&platform=pc");
        JSONObject account = profile.optJSONObject("data");
        if (!profile.optBoolean("success") || account == null
                || account.optString("nickname", account.optString("nick_name")).trim().isEmpty())
            throw new IOException("UC账号验证失败，请重新授权");
        // member 使用已验证账号会话下发下载 Cookie，无需先请求网盘首页。
        JSONObject check = request("https://pc-api.uc.cn/1/clouddrive/member?pr=UCBrowser&fr=pc&uc_param_str=");
        JSONObject identity = check.optJSONObject("data");
        if (check.optInt("code", -1) != 0 || identity == null || cookies.getOrDefault("__puus", "").isEmpty())
            throw new IOException("UC网盘账号验证失败，请重新授权");
        String uid = identity.optString("uid", account.optString("uid"));
        String name = identity.optString("nickname", account.optString("nickname", account.optString("nick_name", "UC用户")));
        synchronized (this) {
            if (cancelled) throw new IOException("授权已取消");
            saver.save(cookie(), "personal-" + (uid.isEmpty() ? UUID.randomUUID().toString() : uid), name);
        }
        return true;
    }

    public synchronized void cancel() { cancelled = true; Call call = active; if (call != null) call.cancel(); }
}
