package com.fongmi.android.tv.update;

import com.fongmi.tv.core.TvCore;

import android.os.Build;

import com.fongmi.android.tv.api.config.ServiceEndpoint;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** A subscription must never supply the updater's server, DNS, headers or TLS settings. */
public final class UpdateService {
    public static final String DISABLED = "未配置可用的更新服务，在线检查已停用";
    private static final String REPOSITORY = "MaoLikeQvQ/MQTV-APP";
    public static final String GITHUB_LATEST = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    private static final Pattern TAG = Pattern.compile("v?((0|[1-9][0-9]{0,7})\\.([0-9])\\.([0-9]))");
    private static final long MAX_SIZE = 500L * 1024 * 1024;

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

    public static boolean githubEnabled() {
        return GITHUB_LATEST.equals(TvCore.options().appUpdateUrl());
    }

    public record Delta(String url, String hash, long size) {}

    public record Offer(String url, String hash, long size, long code, String version, String notes, Delta delta) {}

    public static Offer check() throws Exception {
        return check("leanback".equals(TvCore.options().flavor()) ? "TV" : "Phone");
    }

    public static Offer check(String device) throws Exception {
        if (!enabled()) throw new IOException(DISABLED);
        if (githubEnabled()) {
            var request = new Request.Builder().url(GITHUB_LATEST)
                    .header("Accept", "application/vnd.github+json").header("User-Agent", "MQTV").build();
            try (var response = client().newCall(request).execute()) {
                // A public repository without published releases returns 404.
                if (response.code() == 404) return null;
                if (!response.isSuccessful() || response.body() == null) throw new IOException("检查 GitHub 更新失败");
                return githubRelease(new JSONObject(response.body().string()), device);
            }
        }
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
                    || !hash.matches("(?i)[0-9a-f]{64}") || size <= 0 || size > MAX_SIZE)
                throw new IOException("更新包信息无效");
            return new Offer(download, hash, size, code, json.getString("versionName"), json.optString("notes"), null);
        }
    }

    public static Offer githubRelease(JSONObject release, String device) throws Exception {
        if (!"TV".equals(device) && !"Phone".equals(device) && !"Tablet".equals(device))
            throw new IOException("未知的更新设备类型");
        if (release.getBoolean("draft") || release.getBoolean("prerelease")) return null;
        String tag = release.getString("tag_name");
        var parts = TAG.matcher(tag);
        if (!parts.matches()) throw new IOException("GitHub 发布版本号无效");
        // MQTV assigns one decimal digit each to minor and patch, e.g. v7.0.1 → 701.
        long code = Long.parseLong(parts.group(2)) * 100 + Integer.parseInt(parts.group(3)) * 10
                + Integer.parseInt(parts.group(4));
        if (code > 2_100_000_000L) throw new IOException("GitHub 发布版本号无效");
        if (code <= TvCore.options().versionCode()) return null;
        String version = parts.group(1);
        String name = "MQTV-" + device + "-" + version + ".apk";
        String url = "https://github.com/" + REPOSITORY + "/releases/download/" + tag + "/" + name;
        var assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null || !name.equals(asset.optString("name"))) continue;
            String digest = asset.optString("digest");
            long size = asset.optLong("size");
            if (!"uploaded".equals(asset.optString("state")) || !url.equals(asset.optString("browser_download_url"))
                    || !digest.matches("sha256:[0-9a-fA-F]{64}") || size <= 0 || size > MAX_SIZE)
                throw new IOException("GitHub 安装包信息无效");
            String notes = release.isNull("body") ? "" : release.optString("body");
            return new Offer(url, digest.substring("sha256:".length()), size, code, version, notes,
                    findDelta(assets, url, size));
        }
        throw new IOException("GitHub 当前版本缺少 " + device + " 安装包");
    }

    private static Delta findDelta(org.json.JSONArray assets, String apk, long fullSize) {
        String url = apk.substring(0, apk.length() - 4) + "-from-" + TvCore.options().versionCode() + ".mqd";
        String name = url.substring(url.lastIndexOf('/') + 1);
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null || !name.equals(asset.optString("name"))) continue;
            long size = asset.optLong("size");
            String digest = asset.optString("digest");
            if ("uploaded".equals(asset.optString("state")) && url.equals(asset.optString("browser_download_url"))
                    && digest.matches("sha256:[0-9a-fA-F]{64}") && size > 36 && size < fullSize)
                return new Delta(url, digest.substring(7), size);
        }
        return null;
    }
}
