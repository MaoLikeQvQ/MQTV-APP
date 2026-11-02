package com.fongmi.android.tv.api.netdisk;

import android.os.Bundle;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.loader.BaseLoader;
import org.json.JSONObject;
import org.jsoup.Jsoup;

/** Opt-in checks never print credentials, share links, selected file tokens, or signed media URLs. */
public final class NativeQuarkChecks {
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    private static void authorizationChecks() throws Exception {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        var server = new fi.iki.elonen.NanoHTTPD("127.0.0.1", 0) {
            @Override public Response serve(IHTTPSession session) {
                int round = calls.incrementAndGet();
                return newFixedLengthResponse(round == 1 ? Response.Status.OK : Response.Status.UNAUTHORIZED, "application/json",
                        round == 1 ? "{\"provider\":\"quark\",\"accountId\":\"test-account\",\"name\":\"测试账号\",\"credential\":{\"cookie\":\"test-only-cookie\"}}" : "{}");
            }
        };
        server.start();
        var constructor = QuarkAuthorization.class.getDeclaredConstructor(String.class, String.class);constructor.setAccessible(true);
        String endpoint = "http://127.0.0.1:" + server.getListeningPort() + "/api/authorizations/quark";
        String store = "test-only-" + java.util.UUID.randomUUID();
        QuarkAuthorization auth = constructor.newInstance(endpoint, store);
        try {
            auth.redeem("test-code");
            check(auth.authorized() && auth.cookie().equals("test-only-cookie") && calls.get() == 1, "Authorization cache reuse");
            try { auth.redeem("invalid-test-code");throw new AssertionError("Invalid code accepted"); }
            catch (java.io.IOException expected) { check(auth.authorized() && auth.cookie().equals("test-only-cookie"), "Failed replacement removed old account"); }
            var original = auth.session();auth.updateCookie(original, "test-only-updated");auth.updateCookie(original, "stale-cookie");
            check(auth.cookie().equals("test-only-updated"), "Stale response overwrote session");
            auth.saveFile(original.accountId(), "test-share:file", "saved-file");
            QuarkAuthorization restored = constructor.newInstance(endpoint, store);
            check(restored.cookie().equals("test-only-updated") && restored.savedFile(original.accountId(), "test-share:file").equals("saved-file"), "Encrypted state restart");
            auth.invalid("old-response-cookie");check(auth.authorized(), "Stale 401 removed current account");
            auth.personal("test-only-personal", "test-personal", "本机测试");
            check(auth.metadata().optBoolean("local") && !auth.metadata().has("cookie"), "Personal metadata");
            auth.invalid("test-only-personal");check(!auth.authorized(), "Personal invalidation");
        } finally {
            server.stop();
            var field = QuarkAuthorization.class.getDeclaredField("file");field.setAccessible(true);
            ((android.util.AtomicFile) field.get(auth)).delete();
        }
    }
    private static void proxyChecks() throws Exception {
        java.util.List<okhttp3.Request> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
        var client = new okhttp3.OkHttpClient.Builder().addInterceptor(chain -> {
            var request = chain.request();requests.add(request);
            boolean manifest = request.url().encodedPath().endsWith(".m3u8");
            String body = manifest ? "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\nhttps://cdn.example.test/video.ts\n" : "sample-media";
            return new okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(manifest ? 200 : 206).message("OK")
                    .header("Content-Type", manifest ? "application/vnd.apple.mpegurl" : "video/mp2t").header("Content-Range", "bytes 0-11/12")
                    .body(okhttp3.ResponseBody.create(okhttp3.MediaType.parse(manifest ? "application/vnd.apple.mpegurl" : "video/mp2t"), body)).build();
        }).build();
        var proxy = new QuarkMediaProxy("https://drive-pc.quark.cn/root.m3u8", "test-only-cookie", client);
        proxy.start();
        try {
            String playlist;
            try (var response = QuarkDrive.CLIENT.newCall(new okhttp3.Request.Builder().url(proxy.url()).build()).execute()) {
                check(response.code() == 200, "Proxy manifest status");playlist = response.body().string();
            }
            check(!playlist.contains("https://") && playlist.contains("URI=\"/"), "Manifest/key not rewritten");
            String segment = playlist.lines().filter(line -> !line.startsWith("#") && !line.isBlank()).findFirst().orElseThrow();
            String base = new java.net.URI(proxy.url()).resolve(segment).toString();
            try (var response = QuarkDrive.CLIENT.newCall(new okhttp3.Request.Builder().url(base).header("Range", "bytes=0-11").build()).execute()) {
                check(response.code() == 206 && response.body().string().equals("sample-media"), "Proxy range body/status");
                check("bytes 0-11/12".equals(response.header("Content-Range")), "Proxy Content-Range lost");
            }
            var media = requests.get(requests.size() - 1);
            check(media.header("Cookie") == null && "bytes=0-11".equals(media.header("Range")), "Cookie leaked to CDN or range lost");
            check("test-only-cookie".equals(requests.get(0).header("Cookie")), "Quark credential missing");
            String unknown = new java.net.URI(proxy.url()).resolve("/unknown").toString();
            try (var response = QuarkDrive.CLIENT.newCall(new okhttp3.Request.Builder().url(unknown).build()).execute()) { check(response.code() == 404, "Unknown proxy resource accepted"); }
        } finally { proxy.stop(); }
    }
    public static Bundle run(Bundle args) throws Exception {
        Bundle result = new Bundle();
        check(WoggSpider.supports("csp_Wogg") && WoggSpider.supports("csp_WoGGGuard") && WoggSpider.supports("csp_WoggGuard"), "Supported adapters");
        check(!WoggSpider.supports("csp_Other"), "Unrelated plugin changed");
        String html = "<div class='module-search-item'><a href='/voddetail/1.html'><img data-src='/cover.jpg'></a><a title='凡人修仙传' href='/voddetail/1.html'>凡人修仙传</a><span class='video-serial'>更新中</span></div><a title='external' href='https://evil.test/voddetail/2.html'>外部</a>";
        var parsed = WoggSpider.search(Jsoup.parse(html, "https://www.wogg.net/"));
        check(parsed.length() == 1 && parsed.getJSONObject(0).getString("vod_name").equals("凡人修仙传"), "Search cards/duplicate/external links");
        check(parsed.getJSONObject(0).getString("vod_pic").equals("https://www.wogg.net/cover.jpg"), "Search poster");
        check(QuarkDrive.shareId("https://pan.quark.cn/s/abc123?pwd=AB12").equals("abc123"), "Share ID");
        for (String bad : java.util.List.of("http://pan.quark.cn/s/a", "https://pan.quark.cn.evil.test/s/a", "https://u:p@pan.quark.cn/s/a", "https://pan.quark.cn/s/")) {
            boolean rejected = false;
            try { QuarkDrive.shareId(bad); } catch (java.io.IOException expected) { rejected = true; }
            check(rejected, "Invalid share accepted");
        }
        check(QuarkDrive.naturalKey("第2集").compareTo(QuarkDrive.naturalKey("第10集")) < 0, "Episode numeric order");
        check(QuarkDrive.mergeCookies("a=old; b=x", java.util.List.of("a=new; Path=/", "c=y=z; Secure")).equals("a=new; b=x; c=y=z"), "Response cookie merge");
        try { QuarkDrive.decode(200, "share/sharepage/token", new JSONObject().put("status", 200).put("code", 41006));throw new AssertionError("Expired share accepted"); }
        catch (java.io.IOException expected) { check(expected.getMessage().contains("授权保留"), "Expired share changed authorization"); }
        authorizationChecks();
        NativeAuthorizationRefreshChecks.run();
        proxyChecks();
        result.putString("unitChecks", "PASS: adapter routing, HTML cards/posters, share validation, episode order, cookie merge, expired share, encrypted authorization reuse/restart/failed replacement, loopback HLS/key rewrite, ranges, CDN cookie isolation");
        if ("true".equals(args.getString("quarkLive"))) {
            var source = SearchSources.initialSites().stream().filter(site -> site.getKey().equals(args.getString("sourceKey"))).findFirst().orElseThrow(() -> new AssertionError("Requested source missing"));
            var spider = BaseLoader.get().getSpider(source.getKey(), source.getApi(), source.getExt(), source.getJar());
            check(spider instanceof WoggSpider, "JAR used instead of built-in adapter");
            JSONObject search = new JSONObject(spider.searchContent(args.getString("searchKeyword", "凡人修仙传"), false));
            var items = search.getJSONArray("list");check(items.length() > 0, "Live search empty");
            result.putInt("searchItems", items.length());result.putString("source", source.getName());
            result.putBoolean("authorized", QuarkAuthorization.get().authorized());
            if ("true".equals(args.getString("quarkDetail"))) {
                JSONObject item = items.getJSONObject(0);
                for (int i=0;i<items.length();i++) if (items.getJSONObject(i).getString("vod_name").equals(args.getString("searchKeyword", "凡人修仙传"))) { item = items.getJSONObject(i); break; }
                JSONObject video = new JSONObject(spider.detailContent(java.util.List.of(item.getString("vod_id")))).getJSONArray("list").getJSONObject(0);
                String[] episodes = video.getString("vod_play_url").split("#");check(episodes.length > 0, "Live episodes missing");
                result.putInt("episodes", episodes.length);
                if ("true".equals(args.getString("quarkPlay"))) {
                    String id = episodes[0].substring(episodes[0].indexOf('$') + 1);
                    String media = new JSONObject(spider.playerContent("夸克", id, java.util.List.of())).getString("url");
                    check(media.startsWith("http://127.0.0.1:"), "Playback URL escaped native proxy");
                    try (var response = QuarkDrive.CLIENT.newCall(new okhttp3.Request.Builder().url(media).header("Range", "bytes=0-4095").build()).execute()) {
                        check(response.isSuccessful() && response.body() != null, "Media proxy response");
                        byte[] bytes = response.body().byteStream().readNBytes(4096);check(bytes.length > 0, "Media proxy empty");
                        result.putInt("mediaBytes", bytes.length);
                    }
                }
            }
        }
        result.putString("result", "PASS");return result;
    }
}
