package com.fongmi.android.tv.api.netdisk;

import android.net.Uri;
import android.os.SystemClock;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** 与桌面端相同的夸克分享、转存和播放协议；凭证与文件令牌不交给 WebView。 */
public final class QuarkDrive {
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36";
    static final OkHttpClient CLIENT = new OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).followRedirects(false).build();
    private static final QuarkDrive INSTANCE = new QuarkDrive();
    private final Map<String, Episode> episodes = new LinkedHashMap<>();
    private QuarkMediaProxy proxy;

    public static class AuthorizationException extends IOException {
        AuthorizationException(String message) { super(message); }
    }

    private record Episode(String account, String share, String passcode, String parent, int page,
                           String fid, String name, long created) { }
    private record Folder(String id, String path) { }
    public static QuarkDrive get() { return INSTANCE; }

    static boolean https(String value) {
        HttpUrl url = HttpUrl.parse(value);
        return url != null && url.isHttps() && url.username().isEmpty() && url.password().isEmpty();
    }

    static String text(String url) throws IOException {
        if (!https(url)) throw new IOException("站点地址需要 HTTPS");
        Request request = new Request.Builder().url(url).header("User-Agent", UA).build();
        for (int i = 0; i < 6; i++) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            try (Response response = CLIENT.newCall(request).execute()) {
                if (response.isRedirect()) {
                    HttpUrl next = response.request().url().resolve(response.header("Location", ""));
                    if (next == null || !https(next.toString())) throw new IOException("站点跳转地址无效");
                    request = request.newBuilder().url(next).build();continue;
                }
                if (!response.isSuccessful() || response.body() == null) throw new IOException("站点请求失败（HTTP " + response.code() + "）");
                if (response.body().contentLength() > 4 * 1024 * 1024) throw new IOException("站点响应过大");
                try (var input = response.body().byteStream()) {
                    byte[] bytes = input.readNBytes(4 * 1024 * 1024 + 1);
                    if (bytes.length > 4 * 1024 * 1024) throw new IOException("站点响应过大");
                    return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        }
        throw new IOException("站点跳转次数过多");
    }

    private static QuarkAuthorization.Session session() throws IOException {
        try { return QuarkAuthorization.get().session(); }
        catch (IOException e) { throw new AuthorizationException(e.getMessage()); }
    }

    private static void sameAccount(String account) throws IOException {
        if (!session().accountId().equals(account)) throw new AuthorizationException("夸克账号已变化，请重新打开详情");
    }

    private static JSONObject api(String account, String path, JSONObject body) throws IOException {
        QuarkAuthorization authorization = QuarkAuthorization.get();
        QuarkAuthorization.Session session = session();
        if (!session.accountId().equals(account)) throw new AuthorizationException("夸克账号已变化，请重新打开详情");
        Request.Builder builder = new Request.Builder().url("https://drive-pc.quark.cn/1/clouddrive/" + path)
                .header("Cookie", session.cookie()).header("User-Agent", UA).header("Referer", "https://pan.quark.cn/");
        if (body != null) builder.post(RequestBody.create(MediaType.parse("application/json"), body.toString()));
        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
        try (Response response = CLIENT.newCall(builder.build()).execute()) {
            String cookie = mergeCookies(session.cookie(), response.headers("Set-Cookie"));
            if (!cookie.equals(session.cookie())) authorization.updateCookie(session, cookie);
            JSONObject data = null;
            if (response.body() != null) {
                byte[] bytes = response.body().byteStream().readNBytes(4 * 1024 * 1024 + 1);
                if (bytes.length > 4 * 1024 * 1024) throw new IOException("夸克响应过大");
                try { data = new JSONObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8)); }
                catch (Exception ignored) { }
            }
            if (response.code() == 401 || data != null && data.optInt("status", 200) == 401) {
                // Do not replay a transfer. A later explicit request may use another managed account.
                authorization.invalid(cookie);
                throw new AuthorizationException("夸克授权已失效，请重新打开详情或在授权管理中重新授权");
            }
            return decode(response.code(), path, data);
        }
    }

    static JSONObject decode(int status, String path, JSONObject data) throws IOException {
        if (path.startsWith("share/") && data != null && (data.optInt("code") == 41004 || data.optInt("code") == 41006))
            throw new IOException("分享中的文件已删除或分享已失效，请切换来源；当前授权保留");
        if (status < 200 || status >= 300) throw new IOException("夸克请求失败（HTTP " + status + "）；当前授权保留");
        if (data == null) throw new IOException("夸克响应格式无效");
        if (data.optInt("status", 200) != 200 || data.optInt("code", 0) != 0)
            throw new IOException("夸克请求未成功（代码 " + data.optInt("code") + "）；当前授权保留");
        return data;
    }

    static String mergeCookies(String current, List<String> updates) {
        Map<String, String> pairs = new LinkedHashMap<>();
        for (String part : current.split(";")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2) pairs.put(pair[0], pair[1]);
        }
        for (String part : updates) {
            String[] pair = part.split(";", 2)[0].split("=", 2);
            if (pair.length == 2) pairs.put(pair[0].trim(), pair[1]);
        }
        List<String> values = new ArrayList<>();
        pairs.forEach((key, value) -> values.add(key + "=" + value));
        return String.join("; ", values);
    }

    private static JSONObject json(Object... pairs) throws IOException {
        try {
            JSONObject object = new JSONObject();
            for (int i = 0; i < pairs.length; i += 2) object.put((String) pairs[i], pairs[i + 1]);
            return object;
        } catch (Exception e) { throw new IOException("夸克请求参数无效"); }
    }

    static String shareId(String share) throws IOException {
        HttpUrl url = HttpUrl.parse(share);
        if (!https(share) || url == null || !url.host().equals("pan.quark.cn") || url.pathSegments().size() < 2
                || !url.pathSegments().get(0).equals("s") || !url.pathSegments().get(1).matches("[A-Za-z0-9]+"))
            throw new IOException("仅支持有效的 HTTPS 夸克分享");
        return url.pathSegments().get(1);
    }

    private static String token(String account, String share, String passcode) throws IOException {
        JSONObject response = api(account, "share/sharepage/token?pr=ucpro&fr=pc", json("pwd_id", shareId(share), "passcode", passcode));
        String token = response.optJSONObject("data") == null ? "" : response.optJSONObject("data").optString("stoken");
        if (token.isEmpty()) throw new IOException("分享未返回访问令牌，请检查提取码");
        return token;
    }

    private static String query(String path, Object... pairs) {
        HttpUrl.Builder url = HttpUrl.parse("https://drive-pc.quark.cn/1/clouddrive/" + path).newBuilder()
                .addQueryParameter("pr", "ucpro").addQueryParameter("fr", "pc");
        for (int i = 0; i < pairs.length; i += 2) url.addQueryParameter((String) pairs[i], String.valueOf(pairs[i + 1]));
        return path + "?" + url.build().encodedQuery();
    }

    private static JSONObject listing(String account, String share, String token, String parent, int page) throws IOException {
        return api(account, query("share/sharepage/detail", "pwd_id", shareId(share), "stoken", token,
                "pdir_fid", parent, "_page", page, "_size", 100, "_fetch_total", 1, "_sort", "file_type:asc,file_name:asc"), null);
    }

    /** 命中完整快照时立即恢复稳定选集 ID，后台扫描另行刷新。 */
    public List<String> cachedEpisodes(String share) throws IOException {
        String account = session().accountId();
        return publish(readEpisodes(account, share));
    }

    private LinkedHashMap<String, Episode> readEpisodes(String account, String share) throws IOException {
        var found = new LinkedHashMap<String, Episode>();
        JSONObject cached = QuarkPlaybackCache.get("share:" + com.github.catvod.utils.Crypto.md5(account + "\u0000" + share));
        JSONObject items = cached == null ? null : cached.optJSONObject("episodes");
        JSONArray order = cached == null ? null : cached.optJSONArray("order");
        if (items != null && order != null) for (int i = 0; i < order.length(); i++) {
            String id = order.optString(i);
            JSONObject item = items.optJSONObject(id);
            if (item != null) found.put(id, decodeEpisode(item));
        }
        // The last watched file must be available before a fresh scan reaches its directory.
        JSONObject resume = QuarkPlaybackCache.resumeEpisodes(account, share);
        for (var ids = resume.keys(); ids.hasNext();) {
            String id = ids.next();
            found.putIfAbsent(id, decodeEpisode(resume.optJSONObject(id)));
        }
        return found;
    }

    private static Episode decodeEpisode(JSONObject item) {
        return new Episode(item.optString("account"), item.optString("share"), item.optString("passcode"),
                item.optString("parent"), item.optInt("page", 1), item.optString("fid"), item.optString("name"), SystemClock.elapsedRealtime());
    }

    private static JSONObject encodeEpisode(Episode e) throws IOException {
        return json("account", e.account(), "share", e.share(), "passcode", e.passcode(),
                "parent", e.parent(), "page", e.page(), "fid", e.fid(), "name", e.name());
    }

    private List<String> publish(LinkedHashMap<String, Episode> found) {
        synchronized (episodes) {
            List<String> output = new ArrayList<>();
            for (var entry : found.entrySet()) {
                if (episodes.size() >= 20000 && !episodes.containsKey(entry.getKey())) episodes.remove(episodes.keySet().iterator().next());
                episodes.put(entry.getKey(), entry.getValue());
                output.add(entry.getValue().name().replace('$', '＄').replace('#', '＃') + "$quark-native:" + entry.getKey());
            }
            return output;
        }
    }

    public List<String> episodes(String share) throws IOException { return episodes(share, ignored -> {}); }

    /** 逐页发布已扫描选集；旧顺序保留、新文件追加，失败不覆盖上次完整快照。 */
    public List<String> episodes(String share, java.util.function.Consumer<List<String>> progress) throws IOException {
        boolean privateScan = com.fongmi.android.tv.setting.Setting.isIncognito();
        String account = session().accountId();
        String passcode = Uri.parse(share).getQueryParameter("pwd");
        if (passcode == null) passcode = "";
        var found = readEpisodes(account, share);
        if (!found.isEmpty()) progress.accept(publish(found));
        String token = token(account, share, passcode);
        var queue = new ArrayDeque<Folder>(); queue.add(new Folder("0", ""));
        var seen = new HashSet<String>();
        int videos = 0;
        while (!queue.isEmpty()) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            Folder folder = queue.remove();
            if (!seen.add(folder.id())) continue;
            if (seen.size() > 1000) throw new IOException("分享目录数量超过解析上限");
            for (int page = 1; page <= 1000; page++) {
                JSONObject response = listing(account, share, token, folder.id(), page);
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                JSONArray files = response.optJSONObject("data") == null ? null : response.optJSONObject("data").optJSONArray("list");
                if (files == null) throw new IOException("分享文件列表格式无效");
                boolean changed = false;
                for (int i = 0; i < files.length(); i++) {
                    JSONObject file = files.optJSONObject(i);
                    if (file == null || file.optString("fid").isEmpty()) throw new IOException("分享文件 ID 缺失");
                    String name = file.optString("file_name", "未命名");
                    if (file.optBoolean("dir")) queue.add(new Folder(file.optString("fid"), folder.path() + name + " / "));
                    else if ("video".equals(file.optString("category")) || "video".equals(file.optString("obj_category"))
                            || name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(mp4|mkv|mov|avi|ts|flv|webm|m4v)$")) {
                        String id = com.github.catvod.utils.Crypto.md5(account + "\u0000" + share + "\u0000" + folder.id() + "\u0000" + file.optString("fid"));
                        found.put(id, new Episode(account, share, passcode, folder.id(), page, file.optString("fid"), name, SystemClock.elapsedRealtime()));
                        changed = true;
                        if (++videos > 10000) throw new IOException("分享选集数量超过解析上限");
                    }
                }
                sameAccount(account);
                if (changed) progress.accept(publish(found));
                int total = response.optJSONObject("metadata") == null ? -1 : response.optJSONObject("metadata").optInt("_total", -1);
                if (files.length() < 100 || total >= 0 && page * 100 >= total) break;
                if (page == 1000) throw new IOException("分享文件数量超过解析上限");
            }
        }
        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
        if (videos == 0) throw new IOException("该夸克分享没有可播放选集");
        sameAccount(account);
        try {
            JSONObject items = new JSONObject();
            JSONArray order = new JSONArray();
            for (var entry : found.entrySet()) {
                Episode e = entry.getValue();
                order.put(entry.getKey());
                items.put(entry.getKey(), encodeEpisode(e));
            }
            if (!privateScan) QuarkPlaybackCache.put("share:" + com.github.catvod.utils.Crypto.md5(account + "\u0000" + share),
                    json("account", account, "episodes", items, "order", order));
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法保存夸克选集缓存"); }
        return publish(privateScan || com.fongmi.android.tv.setting.Setting.isIncognito() ? found : readEpisodes(account, share));
    }

    static String naturalKey(String name) {
        var matcher = java.util.regex.Pattern.compile("[0-9]+").matcher(name);
        StringBuilder result = new StringBuilder();
        int end = 0;
        while (matcher.find()) {
            result.append(name, end, matcher.start()).append(String.format(java.util.Locale.ROOT, "%020d", Long.parseLong(matcher.group().length() > 18 ? matcher.group().substring(0, 18) : matcher.group())));
            end = matcher.end();
        }
        return result.append(name.substring(end)).toString();
    }

    /** 复用已转存文件，首次播放仅将用户所选视频保存至 MQTV 目录。 */
    public synchronized String play(String id) throws IOException {
        if (!id.startsWith("quark-native:")) throw new IOException("夸克选集无效，请重新打开详情");
        Episode episode;
        synchronized (episodes) { episode = episodes.get(id.substring("quark-native:".length())); }
        if (episode == null) {
            JSONObject cached = QuarkPlaybackCache.findEpisode(session().accountId(), id.substring("quark-native:".length()));
            if (cached != null) episode = decodeEpisode(cached);
        }
        if (episode == null) throw new IOException("夸克选集已过期，请重新打开详情");
        String account = episode.account();sameAccount(account);
        // A user may leave before the remaining directories finish scanning.
        // Persist the chosen file identity so history can still resume after process death.
        String selectedId = id.substring("quark-native:".length());
        try {
            if (QuarkPlaybackCache.get("selected:" + selectedId) == null)
                QuarkPlaybackCache.put("selected:" + selectedId, json("account", account,
                        "episodes", new JSONObject().put(selectedId, encodeEpisode(episode))));
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法保存夸克选集记录"); }
        QuarkAuthorization authorization = QuarkAuthorization.get();
        String key = shareId(episode.share()) + ":" + episode.fid();
        String saved = authorization.savedFile(account, key);
        if (saved.isEmpty()) {
            String token = token(account, episode.share(), episode.passcode());
            JSONObject response = listing(account, episode.share(), token, episode.parent(), episode.page());
            JSONArray files = response.optJSONObject("data") == null ? null : response.optJSONObject("data").optJSONArray("list");
            JSONObject selected = null;
            if (files != null) for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file != null && episode.fid().equals(file.optString("fid"))) selected = file;
            }
            if (selected == null || selected.optString("share_fid_token").isEmpty()) throw new IOException("文件已变化，请重新打开详情");
            String folder = playbackFolder(account);
            JSONObject save = api(account, "share/sharepage/save?pr=ucpro&fr=pc", json("fid_list", new JSONArray().put(episode.fid()),
                    "fid_token_list", new JSONArray().put(selected.optString("share_fid_token")), "to_pdir_fid", folder,
                    "pwd_id", shareId(episode.share()), "stoken", token, "pdir_fid", episode.parent(), "scene", "link"));
            String task = save.optJSONObject("data") == null ? "" : save.optJSONObject("data").optString("task_id");
            if (task.isEmpty()) throw new IOException("保存任务未返回 ID");
            for (int retry = 0; retry < 20; retry++) {
                if (retry > 0) try { Thread.sleep(500); } catch (InterruptedException e) { Thread.currentThread().interrupt();throw new java.io.InterruptedIOException(); }
                JSONObject status = api(account, query("task", "task_id", task, "retry_index", retry), null).optJSONObject("data");
                if (status == null) throw new IOException("保存任务响应无效");
                JSONObject savedData = status.optJSONObject("save_as");
                JSONArray ids = savedData == null ? status.optJSONArray("save_as_top_fids") : savedData.optJSONArray("save_as_top_fids");
                if (ids != null && !ids.optString(0).isEmpty()) { saved = ids.optString(0);break; }
                if (status.optInt("status") == 2) throw new IOException("夸克保存任务失败");
            }
            if (saved.isEmpty()) throw new IOException("文件保存尚未完成，请稍后重试");
            authorization.saveFile(account, key, saved);
        }
        JSONObject play = api(account, "file/v2/play?pr=ucpro&fr=pc", json("fid", saved, "resolutions", "normal,low,high,super,2k,4k", "supports", "fmp4"));
        JSONArray videos = play.optJSONObject("data") == null ? null : play.optJSONObject("data").optJSONArray("video_list");
        String target = "";
        if (videos != null) for (int i = 0; i < videos.length(); i++) {
            JSONObject video = videos.optJSONObject(i);
            JSONObject info = video == null ? null : video.optJSONObject("video_info");
            if (info != null && !info.optString("url").isEmpty()) { target = info.optString("url");break; }
        }
        if (target.isEmpty()) throw new IOException("账号未返回视频地址，可能受账号权益或文件格式限制");
        sameAccount(account);
        QuarkMediaProxy next = new QuarkMediaProxy(target, session().cookie());
        next.start();
        if (proxy != null) proxy.stop();
        proxy = next;
        return next.url();
    }

    private static String playbackFolder(String account) throws IOException {
        // Paginate instead of creating a duplicate folder when the account contains >100 entries.
        for (int page = 1; page <= 1000; page++) {
            JSONObject result = api(account, query("file/sort", "pdir_fid", "0", "_page", page, "_size", 100, "_sort", "file_type:asc,file_name:asc"), null);
            JSONArray files = result.optJSONObject("data") == null ? null : result.optJSONObject("data").optJSONArray("list");
            if (files == null) throw new IOException("账号文件列表格式无效");
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file != null && file.optBoolean("dir") && "MQTV".equals(file.optString("file_name"))) return file.optString("fid");
            }
            if (files.length() < 100) break;
            if (page == 1000) throw new IOException("账号目录数量超过解析上限");
        }
        JSONObject created = api(account, "file?pr=ucpro&fr=pc", json("pdir_fid", "0", "file_name", "MQTV", "dir_path", "", "dir_init_lock", false));
        String fid = created.optJSONObject("data") == null ? "" : created.optJSONObject("data").optString("fid");
        if (fid.isEmpty()) throw new IOException("创建 MQTV 播放目录失败");
        return fid;
    }
}
