package com.fongmi.android.tv.player.media;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** One immutable namespace for a manifest and every resource fetched on its behalf. */
public final class MediaCacheKey {

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private final String prefix;

    private MediaCacheKey(String prefix) {
        this.prefix = prefix;
    }

    public static String scope(int configId, String configUrl, String repository, String siteIdentity, String network) {
        return digest(Integer.toString(configId), configUrl, repository, siteIdentity, network);
    }

    public static MediaCacheKey forItem(String scope, String uri, Map<String, String> headers) {
        // Unbound playback (e.g. casting) may share only within this item, never across requests.
        List<String> fields = new ArrayList<>();
        fields.add(scope == null || scope.isEmpty() ? UUID.randomUUID().toString() : scope);
        fields.add(uri);
        if (headers != null) {
            new TreeMap<>(headers).forEach((name, value) -> {
                fields.add(name);
                fields.add(value);
            });
        }
        return new MediaCacheKey("media2:" + digest(fields.toArray(new String[0])) + ":");
    }

    public String resource(String key) {
        // Byte ranges of the same resource must keep the same Media3 cache key.
        return owns(key) ? key : prefix + digest(key);
    }

    public boolean owns(String key) {
        return key.length() == prefix.length() + 64 && key.startsWith(prefix);
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof MediaCacheKey key && prefix.equals(key.prefix);
    }

    @Override
    public int hashCode() {
        return prefix.hashCode();
    }

    private static String digest(String... fields) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                byte[] value = (field == null ? "" : field).getBytes(StandardCharsets.UTF_8);
                for (int shift = 24; shift >= 0; shift -= 8) digest.update((byte) (value.length >>> shift));
                digest.update(value);
            }
            byte[] bytes = digest.digest();
            char[] hex = new char[2 * bytes.length];
            for (int i = 0; i < bytes.length; i++) {
                hex[2 * i] = HEX[(bytes[i] & 255) >>> 4];
                hex[2 * i + 1] = HEX[bytes[i] & 15];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
