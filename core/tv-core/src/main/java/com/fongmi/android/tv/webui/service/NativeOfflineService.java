package com.fongmi.android.tv.webui.service;

import com.fongmi.tv.core.TvCore;

import android.app.DownloadManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.util.AtomicFile;

import androidx.collection.ArrayMap;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.playback.vod.VodPlayRequest;
import com.fongmi.tv.core.feed.ResourceFeed;
import com.github.catvod.net.OkHttp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Worker-only offline tasks. The bridge never accepts a URL, a destination or an Android row ID. */
final class NativeOfflineService {
    private static final Object LOCK = new Object();
    private static final Set<String> TARGET = Set.of("cid", "siteKey", "vodId", "sourceId", "episodeId");
    private static final Set<String> TASK = Set.of("cid", "taskId");
    private static final Set<String> CHANGE = Set.of("cid", "taskId", "confirm");
    private static final String MOVIES = Environment.DIRECTORY_MOVIES;
    private static final OkHttpClient PUBLIC = new OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(12, TimeUnit.SECONDS)
            .dns(NativeOfflineService::addresses).build();

    private record Media(String url, String title, String episode, String profile) {}
    private record Status(String state, long bytes, long total, boolean owned) {
        boolean active() { return "pending".equals(state) || "downloading".equals(state) || "waiting".equals(state); }
        boolean retryable() { return "failed".equals(state) || "cancelled".equals(state) || "missing".equals(state); }
    }

    static boolean supported() {
        try {
            DownloadManager manager = App.get().getSystemService(DownloadManager.class);
            File dir = App.get().getExternalFilesDir(MOVIES);
            if (manager == null || dir == null || !dir.canWrite()) return false;
            // Some TV firmware exposes the service but has no working downloads provider.
            try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(Long.MAX_VALUE))) {
                return cursor != null;
            }
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    JSONObject execute(String action, JSONObject params) throws Exception {
        synchronized (LOCK) {
            Ledger ledger = new Ledger(params);
            if ("offline.list".equals(action)) {
                fields(params, Set.of("cid"));
                boolean available = supported();
                JSONArray items = new JSONArray();
                if (available) for (int i = 0; i < ledger.rows.length(); i++) {
                    JSONObject row = ledger.rows.getJSONObject(i);
                    items.put(view(row, status(row)));
                }
                return new JSONObject().put("supported", available).put("canPause", false)
                        .put("canResume", false).put("items", items);
            }
            if (!supported()) throw new IllegalStateException("此设备暂不支持离线下载");
            if ("offline.enqueue".equals(action)) {
                fields(params, TARGET);
                JSONObject target = new JSONObject().put("cid", ledger.cid);
                for (String field : List.of("siteKey", "vodId", "sourceId", "episodeId")) {
                    String value = NativeAppInput.text(params.opt(field), field, 512);
                    if (!value.matches("[\\p{L}\\p{N} _.:@+\\-]+") || value.contains("..")) throw unsupported();
                    target.put(field, value);
                }
                if (!target.getString("episodeId").matches("media_[a-f0-9]{64}")) throw unsupported();
                for (int i = 0; i < ledger.rows.length(); i++) {
                    JSONObject row = ledger.rows.getJSONObject(i);
                    if (!row.getString("episodeId").equals(target.getString("episodeId"))) continue;
                    for (String field : TARGET) if (!target.get(field).equals(row.get(field))) throw unsupported();
                    return view(row, status(row));
                }
                return start(ledger, target.put("taskId", UUID.randomUUID().toString())
                        .put("createdAt", System.currentTimeMillis()), -1);
            }
            boolean read = "offline.status".equals(action);
            fields(params, read ? TASK : CHANGE);
            int index = ledger.find(params);
            JSONObject row = ledger.rows.getJSONObject(index);
            Status state = status(row);
            if (read) return view(row, state);
            if (!NativeAppInput.bool(params.opt("confirm"), "confirm")) throw new IllegalArgumentException("请先确认此操作");
            switch (action) {
                case "offline.retry" -> {
                    if (!state.retryable()) throw new IllegalStateException("该任务当前不能重试");
                    return start(ledger, row, index);
                }
                case "offline.cancel" -> {
                    if (!state.active()) throw new IllegalStateException("该任务已停止");
                    remove(row, state);
                    row.put("cancelled", true);
                    ledger.save();
                    return view(row, status(row));
                }
                case "offline.delete" -> {
                    if (state.active()) throw new IllegalStateException("请先取消正在下载的任务");
                    if (state.owned()) remove(row, state);
                    ledger.rows.remove(index);
                    ledger.save();
                    return new JSONObject().put("deleted", true).put("taskId", row.getString("taskId"));
                }
                default -> throw new IllegalArgumentException("不支持的离线操作");
            }
        }
    }

    Uri localFile(JSONObject params) throws Exception {
        synchronized (LOCK) {
            fields(params, TASK);
            Ledger ledger = new Ledger(params);
            JSONObject row = ledger.rows.getJSONObject(ledger.find(params));
            if (!supported() || !"completed".equals(status(row).state())) throw new IllegalStateException("离线文件尚不可用");
            return Uri.fromFile(destination(row));
        }
    }

    private static void fields(JSONObject params, Set<String> allowed) {
        if (params.length() != allowed.size() || !allowed.stream().allMatch(params::has))
            throw new IllegalArgumentException("下载请求参数无效");
    }

    private static JSONObject start(Ledger ledger, JSONObject row, int retryIndex) throws Exception {
        Media media;
        try {
            media = resolve(row);
        } catch (Exception rejected) {
            throw unsupported();
        }
        ledger.checkCurrent();
        if (retryIndex >= 0) {
            if (!media.profile().equals(row.getString("profile"))) throw new IllegalStateException("站点已更新，请重新选择剧集");
            Status previous = status(row);
            if (!previous.retryable()) throw new IllegalStateException("该任务当前不能重试");
            if (previous.owned()) remove(row, previous);
        }
        row.put("title", media.title()).put("episode", media.episode()).put("profile", media.profile())
                .put("attempt", UUID.randomUUID().toString()).put("cancelled", false)
                .put("uriDigest", ResourceFeed.digest(media.url()));
        File file = destination(row);
        if (file.exists()) throw new IllegalStateException("离线文件名冲突");
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(media.url()))
                .setDestinationInExternalFilesDir(App.get(), MOVIES, file.getName())
                .setTitle(media.title()).setDescription(marker(row)).setMimeType("video/mp4");
        DownloadManager manager = App.get().getSystemService(DownloadManager.class);
        long id;
        try {
            id = manager.enqueue(request);
        } catch (RuntimeException failed) {
            throw new IllegalStateException("系统未能创建下载任务");
        }
        if (id <= 0) throw new IllegalStateException("系统未能创建下载任务");
        try {
            row.put("androidId", id);
            if (retryIndex < 0) ledger.rows.put(row);
            ledger.save();
        } catch (Exception failed) {
            // Roll back only the exact ID returned by this enqueue.
            manager.remove(id);
            throw new IllegalStateException("无法保存下载任务");
        }
        return view(row, status(row));
    }

    private static Media resolve(JSONObject row) throws Exception {
        String key = row.getString("siteKey");
        String vodId = row.getString("vodId");
        Site site = VodConfig.get().getSite(key);
        if (site.isEmpty() || !key.equals(site.getKey()) || SiteApi.PUSH.equals(key)
                || (site.getType() != 0 && site.getType() != 1) || !site.getHeader().isEmpty()
                || !site.getClick().isEmpty() || !site.getPlayUrl().isEmpty() || !site.getExt().isEmpty()
                || !site.getJar().isEmpty() || SourcePolicy.netdiskSource(site.getName(), key, site.getApi())) throw unsupported();
        VodConfig owner = VodConfig.ownerOf(site);
        Result policy = new Result();
        owner.bindPlayback(policy, site);
        if (policy.requiresRepositoryNetwork() || owner.getFlags().contains(row.getString("sourceId"))) throw unsupported();
        checkUrl(site.getApi(), false);
        // Use SiteApi's CMS detail wire format on the captured site. Do not run Source.parse(),
        // which can resolve unrelated playlists, or playerContent(), which can invoke extractors.
        ArrayMap<String, String> query = new ArrayMap<>();
        query.put("ac", site.getType() == 0 ? "videolist" : "detail");
        query.put("ids", vodId);
        Result result;
        try (OkHttp.Scope ignored = OkHttp.use(PUBLIC)) {
            result = Result.fromType(site.getType(), SiteApi.call(site, query));
        }
        if (!result.getHeader().isEmpty() || result.getDrm() != null || result.needParse()
                || !result.getClick().isEmpty() || !result.getPlayUrl().isEmpty()) throw unsupported();
        Vod video = result.getList().stream().filter(item -> vodId.equals(item.getId())).findFirst().orElseThrow().setFlags();
        for (Flag flag : video.getFlags()) {
            if (!flag.getFlag().equals(row.getString("sourceId")) || flag.isNetdisk()) continue;
            for (Episode episode : flag.getEpisodes()) {
                if (!episode.stableId(key, vodId, flag.getFlag()).equals(row.getString("episodeId"))) continue;
                if (!VodPlayRequest.create(key, flag, episode).allowsReadAhead(site)) throw unsupported();
                String url = episode.getUrl();
                checkUrl(url, true);
                Request probe = new Request.Builder().url(url).header("Range", "bytes=0-31")
                        .header("Accept-Encoding", "identity").build();
                try (Response response = PUBLIC.newCall(probe).execute()) {
                    String mime = response.header("Content-Type", "").split(";", 2)[0].trim();
                    if ((response.code() != 200 && response.code() != 206)
                            || (!"video/mp4".equalsIgnoreCase(mime) && !"application/octet-stream".equalsIgnoreCase(mime))
                            || response.header("Set-Cookie") != null || response.body() == null
                            || !mp4(new DataInputStream(response.body().byteStream()))) throw unsupported();
                }
                if (VodConfig.ownerOf(site) != owner) throw unsupported();
                return new Media(url, label(video.getName()), label(episode.getName()), policy.getCacheScope());
            }
        }
        throw unsupported();
    }

    private static String label(String value) {
        return value.isBlank() || value.contains("://") ? "离线视频" : value.substring(0, Math.min(128, value.length()));
    }

    private static IllegalArgumentException unsupported() {
        return new IllegalArgumentException("仅支持当前订阅中可直接访问、无需授权的公开 MP4，请检查网络和所选剧集");
    }

    private static void checkUrl(String value, boolean video) throws UnknownHostException {
        URI uri = URI.create(value);
        if (!(value.startsWith("https://") || value.startsWith("http://")) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || value.contains("\\") || (video && !uri.getRawPath().toLowerCase(Locale.ROOT).endsWith(".mp4"))) throw unsupported();
        // OkHttp may bypass the DNS callback for numeric addresses.
        if (uri.getHost().matches("[0-9.]+") || uri.getHost().contains(":")) addresses(uri.getHost());
    }

    private static List<InetAddress> addresses(String host) throws UnknownHostException {
        List<InetAddress> addresses = List.of(InetAddress.getAllByName(host));
        for (InetAddress ip : addresses) {
            if (TvCore.options().debug() && ip.isLoopbackAddress()) continue;
            byte[] b = ip.getAddress();
            boolean shared = b.length == 4 && b[0] == 100 && (b[1] & 192) == 64;
            boolean local = b.length == 16 && (b[0] & 254) == 252;
            if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isSiteLocalAddress()
                    || ip.isLinkLocalAddress() || ip.isMulticastAddress() || shared || local
                    || (b.length == 4 && (b[0] == 0 || (b[0] & 255) >= 240))) throw new UnknownHostException();
        }
        return addresses;
    }

    private static File destination(JSONObject row) throws Exception {
        String attempt = row.getString("attempt");
        if (!attempt.equals(UUID.fromString(attempt).toString())) throw new IllegalStateException("离线记录无效");
        File dir = App.get().getExternalFilesDir(MOVIES);
        if (dir == null) throw new IllegalStateException("离线存储不可用");
        File file = new File(dir.getCanonicalFile(), "tvnext-" + attempt + ".mp4");
        if (!file.equals(file.getCanonicalFile())) throw new IllegalStateException("离线文件路径无效");
        return file;
    }

    private static String marker(JSONObject row) throws Exception {
        return "离线任务 " + row.getString("attempt").substring(0, 12);
    }

    private static boolean mp4(DataInputStream stream) throws IOException {
        int size = stream.readInt();
        return size >= 12 && stream.readInt() == 0x66747970; // ftyp box
    }

    private static boolean complete(File file, long total) {
        if (!file.isFile() || file.length() < 12 || (total > 0 && file.length() != total)) return false;
        try (DataInputStream stream = new DataInputStream(new FileInputStream(file))) {
            return mp4(stream);
        } catch (IOException unavailable) {
            return false;
        }
    }

    private static Status status(JSONObject row) throws Exception {
        if (row.getBoolean("cancelled")) return new Status("cancelled", 0, -1, false);
        Status missing = new Status("missing", 0, -1, false);
        long id = row.getLong("androidId");
        DownloadManager manager = App.get().getSystemService(DownloadManager.class);
        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null) throw new IllegalStateException("无法读取系统下载状态");
            if (!cursor.moveToFirst()) return missing;
            // A recycled system row ID alone is never evidence of ownership.
            String source = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_URI));
            String description = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_DESCRIPTION));
            String local = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
            File file = destination(row);
            if (id <= 0 || id != cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                    || !marker(row).equals(description) || source == null
                    || !row.getString("uriDigest").equals(ResourceFeed.digest(source))
                    || (local != null && !Uri.fromFile(file).equals(Uri.parse(local)))) return missing;
            long bytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            String state = switch (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                case DownloadManager.STATUS_PENDING -> "pending";
                case DownloadManager.STATUS_RUNNING -> "downloading";
                case DownloadManager.STATUS_PAUSED -> "waiting";
                case DownloadManager.STATUS_SUCCESSFUL -> local != null && complete(file, total) ? "completed" : "missing";
                default -> "failed";
            };
            return new Status(state, Math.max(0, bytes), total > 0 ? total : -1, true);
        } catch (RuntimeException unavailable) {
            throw new IllegalStateException("无法读取系统下载状态");
        }
    }

    private static void remove(JSONObject row, Status expected) throws Exception {
        Status now = status(row);
        if (!now.owned() || now.active() != expected.active() || now.retryable() != expected.retryable()) throw new IllegalStateException("任务状态已变化，请刷新");
        DownloadManager manager = App.get().getSystemService(DownloadManager.class);
        if (manager.remove(row.getLong("androidId")) != 1) throw new IllegalStateException("系统未能移除该任务");
    }

    private static JSONObject view(JSONObject row, Status state) throws Exception {
        JSONObject result = new JSONObject();
        for (String name : TARGET) result.put(name, row.get(name));
        for (String name : List.of("taskId", "title", "episode", "createdAt")) result.put(name, row.get(name));
        return result.put("state", state.state()).put("bytes", state.bytes()).put("totalBytes", state.total())
                .put("canRetry", state.retryable()).put("canCancel", state.active()).put("canDelete", !state.active());
    }

    /** Never back up OS row IDs or expose them to JS. Each selected subscription has its own file. */
    private static final class Ledger {
        final int cid;
        final String scope;
        final JSONArray rows;
        final AtomicFile file;

        Ledger(JSONObject params) throws Exception {
            Config config = Config.vod();
            cid = NativeAppInput.currentConfig(params.opt("cid"), config.getId());
            if (config.isEmpty() || cid <= 0) throw new IllegalArgumentException("请先选择点播订阅");
            scope = scope(config);
            file = new AtomicFile(new File(App.get().getNoBackupFilesDir(), "offline-" + scope + ".json"));
            JSONArray loaded;
            try {
                loaded = new JSONArray(new String(file.readFully(), StandardCharsets.UTF_8));
            } catch (java.io.FileNotFoundException firstUse) {
                if (file.getBaseFile().exists()) throw new IllegalStateException("无法读取离线记录");
                loaded = new JSONArray();
            } catch (Exception damaged) {
                throw new IllegalStateException("无法读取离线记录");
            }
            rows = loaded;
        }

        private static String scope(Config config) {
            return ResourceFeed.digest(config.getId() + "\0" + config.getUrl());
        }

        void checkCurrent() {
            if (!scope.equals(scope(Config.vod()))) throw new IllegalStateException("点播订阅已变化，请刷新");
        }

        int find(JSONObject params) throws Exception {
            String id = NativeAppInput.text(params.opt("taskId"), "taskId", 36);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                if (row.getInt("cid") == cid && row.getString("taskId").equals(id)) return i;
            }
            throw new IllegalArgumentException("当前订阅没有该下载任务");
        }

        void save() throws IOException {
            FileOutputStream output = file.startWrite();
            try {
                output.write(rows.toString().getBytes(StandardCharsets.UTF_8));
                file.finishWrite(output);
            } catch (IOException | RuntimeException error) {
                file.failWrite(output);
                throw new IOException("无法保存下载任务");
            }
        }
    }
}
