package com.fongmi.android.tv.api.config;

import java.io.IOException;
import java.net.URI;

/** Build-time services are independent of all user-provided subscriptions. */
public final class ServiceEndpoint {
    private ServiceEndpoint() {}

    public static boolean enabled(String value, boolean debug) {
        if (value == null || value.isBlank()) return false;
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            if (host == null || uri.getUserInfo() != null || uri.getFragment() != null
                    || uri.getPort() == 0 || uri.getPort() > 65535) return false;
            if ("https".equalsIgnoreCase(uri.getScheme())) return true;
            return debug && "http".equalsIgnoreCase(uri.getScheme())
                    && ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host) || "10.0.2.2".equals(host));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    record Authorization(String url, String storageId) {}

    static Authorization authorization(String provider, String base, String override) {
        // Keep the original file identities, including builds that used a per-provider override.
        if (!override.isBlank()) return new Authorization(override, override);
        String storage = switch (provider) {
            case "quark" -> "https://pan.quark.cn/local-authorization";
            case "uc" -> "https://drive.uc.cn/local-authorization";
            default -> throw new IllegalArgumentException("未知网盘");
        };
        String url = base.isBlank() || base.contains("?") || base.contains("#")
                ? "" : base.replaceAll("/+$", "") + "/api/authorizations/" + provider;
        return new Authorization(url, storage);
    }

    static void requireAuthorization(String url, boolean debug) throws IOException {
        if (!enabled(url, debug)) throw new IOException("授权码服务未启用，请使用个人扫码授权");
    }
}
