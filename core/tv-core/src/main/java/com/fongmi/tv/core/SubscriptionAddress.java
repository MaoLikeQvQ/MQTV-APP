package com.fongmi.tv.core;

import java.net.URI;
import java.util.Objects;

/** A subscription is an opaque, user-provided URL. Never rebuild its query from a map. */
public final class SubscriptionAddress {
    private SubscriptionAddress() {}

    public static String validate(String input) {
        if (input != null) {
            String value = input.trim();
            if (value.length() <= 4096) {
                try {
                    URI uri = URI.create(value);
                    boolean http = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
                    if (http && uri.getHost() != null && uri.getPort() != 0 && uri.getPort() <= 65535
                            && uri.getRawFragment() == null) return value;
                } catch (IllegalArgumentException ignored) {
                    // Do not expose the original URI or the parser exception to UI/logs.
                }
            }
        }
        throw new IllegalArgumentException("请输入有效的 HTTP 或 HTTPS 订阅地址");
    }

    public static String displayName(String name, String url) {
        if (name != null && !name.isBlank() && !name.contains("://") && !name.contains("?")
                && !Objects.equals(name, url)) return name.trim();
        try {
            String host = URI.create(url).getHost();
            if (host != null) return host;
        } catch (IllegalArgumentException ignored) {
            // Malformed legacy entries are still removable.
        }
        return "点播订阅";
    }

    /** Older versions created entries implicitly. Only migrate an unambiguous manual choice. */
    public static boolean isManualLegacy(String name, String url, String selectedUrl) {
        return "自定义配置".equals(name) && url != null && !url.isBlank() && url.equals(selectedUrl);
    }
}
