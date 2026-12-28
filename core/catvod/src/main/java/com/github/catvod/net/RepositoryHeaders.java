package com.github.catvod.net;

import java.net.URI;
import java.util.Locale;
import java.util.Map;

/** Only explicitly portable transport metadata may leave the source origin. */
public final class RepositoryHeaders {
    private RepositoryHeaders() {}

    /** Literal hosts match DNS labels. A substring such as example.com.evil.invalid must not qualify. */
    public static boolean matchesHost(String host, String expression) {
        if (host == null || expression == null || expression.isBlank()) return false;
        String rule = expression.trim();
        if (rule.equals("*")) return true;
        String suffix = rule.startsWith("*.") ? rule.substring(2) : rule;
        if (suffix.matches("[A-Za-z0-9.-]+")) {
            String domain = suffix.toLowerCase(Locale.ROOT);
            return host.equalsIgnoreCase(domain) || host.toLowerCase(Locale.ROOT).endsWith("." + domain);
        }
        try {
            return host.matches(rule);
        } catch (IllegalArgumentException invalidRule) {
            return false;
        }
    }

    public static boolean portable(Map<String, String> headers) {
        if (headers == null) return true;
        for (var header : headers.entrySet()) if (!portable(header.getKey(), header.getValue())) return false;
        return true;
    }

    public static boolean portable(String name, String value) {
        if (name == null || value == null || value.contains("\r") || value.contains("\n")) return false;
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "accept", "accept-language", "accept-encoding", "range", "if-range", "user-agent",
                    "cache-control", "pragma", "content-type", "content-length", "transfer-encoding" -> true;
            case "origin", "referer" -> publicOrigin(value);
            default -> false;
        };
    }

    private static boolean publicOrigin(String value) {
        try {
            URI uri = URI.create(value);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && (uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
