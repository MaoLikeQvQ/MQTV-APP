package com.fongmi.android.tv.player.extractor;

import android.net.Uri;

import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Path;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

import okhttp3.HttpUrl;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class Strm implements Source.Extractor {

    private static final long MAX_STRM_BYTES = 64 * 1024;

    @Override
    public boolean match(Uri uri) {
        return UrlUtil.path(uri).toLowerCase(Locale.ROOT).endsWith(".strm");
    }

    @Override
    public String fetch(String url) throws Exception {
        if (url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8)) {
            try (Response response = OkHttp.newCall(OkHttp.noRedirect(), url).execute()) {
                return httpTarget(response, url);
            }
        }
        if (url.startsWith("file://")) url = url.substring(7);
        return firstLine(Path.read(new File(url)));
    }

    static String httpTarget(Response response, String original) throws IOException {
        if (!response.isSuccessful() || response.body().contentLength() >= MAX_STRM_BYTES) return original;
        // A server may return media directly, even for a .strm URL without a declared length.
        try (ResponseBody body = response.peekBody(MAX_STRM_BYTES)) {
            if (body.contentLength() >= MAX_STRM_BYTES) return original;
            String line = firstLine(body.string());
            URI target = new URI(line);
            if (target.getRawAuthority() == null || target.getScheme() == null) return original;
            return switch (target.getScheme().toLowerCase(Locale.ROOT)) {
                // HttpUrl accepts CDN hostnames containing underscores that URI.getHost() rejects.
                case "http", "https" -> HttpUrl.parse(line) != null ? line : original;
                case "rtsp", "rtsps", "rtmp", "rtmps" -> {
                    // Preserve explicitly served playlists without treating arbitrary responses as live streams.
                    String name = response.header("Content-Disposition", "").toLowerCase(Locale.ROOT);
                    boolean playlist = name.contains(".strm") || name.contains(".txt");
                    yield playlist && target.getHost() != null && target.getPort() <= 65535 ? line : original;
                }
                default -> original;
            };
        } catch (URISyntaxException invalid) {
            return original;
        }
    }

    private static String firstLine(String content) {
        if (content.startsWith("\uFEFF")) content = content.substring(1);
        return content.split("\\R", 2)[0].trim();
    }

    @Override
    public void stop() {
    }

    @Override
    public void exit() {
    }
}
