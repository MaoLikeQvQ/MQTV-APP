package com.fongmi.tv.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Keep small and legacy snapshots readable. Bound both Room row size and restored expansion. */
public final class SnapshotCodec {
    private static final String PREFIX = "gzip1:";
    private static final int MAX_ROW = 1536 * 1024;
    private static final int MAX_RAW = 16 * 1024 * 1024;
    private SnapshotCodec() {}

    public static String encode(String json) {
        if (json == null || json.length() < MAX_ROW / 4) return json;
        byte[] raw = json.getBytes(StandardCharsets.UTF_8);
        if (raw.length <= MAX_ROW) return json;
        if (raw.length <= MAX_RAW) {
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (GZIPOutputStream stream = new GZIPOutputStream(bytes)) {
                    stream.write(raw);
                }
                String value = PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
                if (value.length() <= MAX_ROW) return value;
            } catch (IOException impossible) {
                throw new IllegalStateException("无法压缩订阅");
            }
        }
        throw new IllegalArgumentException("订阅内容过大，请精简站点后重试");
    }

    public static String decode(String value) {
        if (value == null || !value.startsWith(PREFIX)) return value;
        if (value.length() > MAX_ROW) return null;
        try (GZIPInputStream input = new GZIPInputStream(new ByteArrayInputStream(
                Base64.getDecoder().decode(value.substring(PREFIX.length()))))) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) {
                if (output.size() + n > MAX_RAW) return null;
                output.write(buffer, 0, n);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        } catch (IOException | IllegalArgumentException corrupt) {
            return null;
        }
    }
}
