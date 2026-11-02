package com.fongmi.android.tv.api.netdisk;

import fi.iki.elonen.NanoHTTPD;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.ResponseBody;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** 绑定回环地址，随机路径仅映射当前播放资源；支持 HLS 子资源与 Range。 */
final class UcMediaProxy extends NanoHTTPD {
    private static final okhttp3.OkHttpClient MEDIA_CLIENT = UcDrive.CLIENT.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).build();
    private static final Pattern URI_ATTRIBUTE = Pattern.compile("URI=\"([^\"]+)\"");
    private final okhttp3.OkHttpClient client;
    private final List<HttpUrl> targets = new ArrayList<>();
    private final String prefix = "/" + UUID.randomUUID() + "/";
    private final String credential;
    private final String credentialHost;
    private final long deadline = android.os.SystemClock.elapsedRealtime() + TimeUnit.HOURS.toMillis(6);
    private final boolean playlist;

    UcMediaProxy(String target, String credential) throws IOException {
        this(target, credential, MEDIA_CLIENT);
    }

    UcMediaProxy(String target, String credential, okhttp3.OkHttpClient client) throws IOException {
        super("127.0.0.1", 0);
        this.client = client;
        if (!UcDrive.https(target)) throw new IOException("视频地址需要 HTTPS");
        this.credential = credential;
        HttpUrl url = HttpUrl.parse(target);
        credentialHost = url.host();
        targets.add(url);
        try (okhttp3.Response probe = upstream(url, "GET", "bytes=0-4095")) {
            if (!probe.isSuccessful() || probe.body() == null) throw new IOException("视频连接失败（HTTP " + probe.code() + "）");
            byte[] first = probe.body().byteStream().readNBytes(7);
            if (first.length == 0) throw new IOException("视频响应为空");
            playlist = new String(first, StandardCharsets.UTF_8).startsWith("#EXTM3U");
        }
    }

    String url() { return "http://127.0.0.1:" + getListeningPort() + path(0); }
    private String path(int id) { return prefix + id + "/stream" + (id == 0 && playlist ? ".m3u8" : ""); }

    private okhttp3.Response upstream(HttpUrl url, String method, String range) throws IOException {
        for (int redirect = 0; redirect < 6; redirect++) {
            if (!UcDrive.https(url.toString())) throw new IOException("视频地址需要 HTTPS");
            Request.Builder builder = new Request.Builder().url(url).method(method, null)
                    .header("User-Agent", UcDrive.UA).header("Referer", "https://drive.uc.cn/");
            if (url.host().equals(credentialHost)) builder.header("Cookie", credential);
            if (range != null) builder.header("Range", range);
            okhttp3.Response response = client.newCall(builder.build()).execute();
            if (!response.isRedirect()) return response;
            HttpUrl next = url.resolve(response.header("Location", ""));response.close();
            if (next == null) throw new IOException("视频跳转地址无效");
            url = next;
        }
        throw new IOException("视频跳转次数过多");
    }

    private synchronized String reference(HttpUrl base, String value) throws IOException {
        HttpUrl target = base.resolve(value);
        if (target == null || !UcDrive.https(target.toString())) throw new IOException("播放列表包含无效资源");
        int id = targets.indexOf(target);
        if (id < 0) {
            if (targets.size() >= 20000) throw new IOException("播放列表过大");
            id = targets.size();targets.add(target);
        }
        return path(id);
    }

    String rewrite(HttpUrl base, String text) throws IOException {
        if (!text.trim().startsWith("#EXTM3U")) throw new IOException("播放列表无效");
        StringBuilder output = new StringBuilder();
        for (String line : text.split("\\r?\\n")) {
            line = line.trim();
            if (!line.isEmpty() && !line.startsWith("#")) line = reference(base, line);
            else {
                var matcher = URI_ATTRIBUTE.matcher(line);
                StringBuffer replaced = new StringBuffer();
                while (matcher.find()) matcher.appendReplacement(replaced, java.util.regex.Matcher.quoteReplacement("URI=\"" + reference(base, matcher.group(1)) + "\""));
                matcher.appendTail(replaced);line = replaced.toString();
            }
            output.append(line).append('\n');
        }
        return output.toString();
    }

    @Override public Response serve(IHTTPSession session) {
        okhttp3.Response upstream = null;
        try {
            if (android.os.SystemClock.elapsedRealtime() > deadline) return newFixedLengthResponse(Response.Status.GONE, MIME_PLAINTEXT, "播放会话已过期");
            if (session.getMethod() != Method.GET && session.getMethod() != Method.HEAD)
                return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "");
            String uri = session.getUri();
            if (!uri.startsWith(prefix)) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "");
            int id = Integer.parseInt(uri.substring(prefix.length()).split("/")[0]);
            HttpUrl target;
            synchronized (this) { target = id >= 0 && id < targets.size() ? targets.get(id) : null; }
            if (target == null) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "");
            boolean manifest = id == 0 && playlist || target.encodedPath().endsWith(".m3u8");
            upstream = upstream(target, session.getMethod().name(), manifest ? null : session.getHeaders().get("range"));
            ResponseBody body = upstream.body();
            Response.Status status = Response.Status.lookup(upstream.code());
            if (status == null) status = Response.Status.INTERNAL_ERROR;
            String mime = upstream.header("Content-Type", "application/octet-stream");
            manifest = manifest || mime.toLowerCase(java.util.Locale.ROOT).contains("mpegurl");
            Response result;
            if (manifest && upstream.isSuccessful() && session.getMethod() != Method.HEAD) {
                if (body == null) throw new IOException("播放列表为空");
                byte[] data = body.byteStream().readNBytes(1024 * 1024 + 1);
                if (data.length > 1024 * 1024) throw new IOException("播放列表过大");
                byte[] rewritten = rewrite(upstream.request().url(), new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
                result = newFixedLengthResponse(status, "application/vnd.apple.mpegurl", new ByteArrayInputStream(rewritten), rewritten.length);
                upstream.close();upstream = null;
            } else {
                okhttp3.Response owned = upstream;
                java.io.InputStream input = body == null ? new ByteArrayInputStream(new byte[0]) : new java.io.FilterInputStream(body.byteStream()) {
                    @Override public void close() throws IOException { try { super.close(); } finally { owned.close(); } }
                };
                long length = body == null ? 0 : body.contentLength();
                result = length >= 0 ? newFixedLengthResponse(status, mime, input, length) : newChunkedResponse(status, mime, input);
                for (String header : List.of("Content-Range", "Accept-Ranges", "ETag", "Last-Modified")) {
                    String value = upstream.header(header);if (value != null) result.addHeader(header, value);
                }
                upstream = null;
            }
            result.addHeader("Cache-Control", "no-store");
            return result;
        } catch (Exception e) {
            if (upstream != null) upstream.close();
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "UC媒体请求失败，请重试或切换来源");
        }
    }
}
