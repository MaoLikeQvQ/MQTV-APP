package com.fongmi.android.tv.update;

import com.fongmi.tv.core.TvCore;

import android.os.Build;

import com.fongmi.android.tv.api.config.ServiceEndpoint;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** A subscription must never supply the updater's server, DNS, headers or TLS settings. */
public final class UpdateService {
    public static final String DISABLED = "未配置可用的更新服务，在线检查已停用";

    private UpdateService() {}

    private static final class Client {
        static final OkHttpClient INSTANCE = new OkHttpClient.Builder().followRedirects(false).build();
    }

    public static OkHttpClient client() {
        return Client.INSTANCE;
    }

    public static boolean enabled() {
        return ServiceEndpoint.enabled(TvCore.options().appUpdateUrl(), TvCore.options().debug());
    }

    public record Offer(String url, String hash, long size, long code, String version, String notes) {}

    public static Offer check() throws Exception {
        if (!enabled()) throw new IOException(DISABLED);
        HttpUrl url = HttpUrl.get(TvCore.options().appUpdateUrl()).newBuilder()
                .addQueryParameter("packageName", TvCore.options().applicationId())
                .addQueryParameter("versionCode", String.valueOf(TvCore.options().versionCode()))
                .addQueryParameter("flavor", TvCore.options().flavor())
                .addQueryParameter("sdk", String.valueOf(Build.VERSION.SDK_INT))
                .addQueryParameter("abis", String.join(",", Build.SUPPORTED_ABIS)).build();
        try (var response = client().newCall(new Request.Builder().url(url).build()).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("检查更新失败");
            JSONObject json = new JSONObject(response.body().string());
            if (json.has("error")) throw new IOException("更新服务暂不可用");
            if (!json.getBoolean("updateAvailable")) return null;
            long code = json.getLong("versionCode");
            if (code <= TvCore.options().versionCode()) return null;
            String path = json.getString("downloadUrl");
            String download = new URL(new URL(TvCore.options().appUpdateUrl()), path).toString();
            String hash = json.getString("sha256");
            long size = json.getLong("size");
            if (path.isBlank() || !ServiceEndpoint.enabled(download, TvCore.options().debug())
                    || !hash.matches("(?i)[0-9a-f]{64}") || size <= 0 || size > 500L * 1024 * 1024)
                throw new IOException("更新包信息无效");
            return new Offer(download, hash, size, code, json.getString("versionName"), json.optString("notes"));
        }
    }
}
