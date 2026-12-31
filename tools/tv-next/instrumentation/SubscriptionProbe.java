package com.fongmi.android.tv.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import com.fongmi.android.tv.api.LiveApi;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.api.loader.EpgLoader;
import com.fongmi.android.tv.api.parser.LiveParser;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.player.extractor.Source;
import com.fongmi.android.tv.player.media.MediaItemFactory;
import com.fongmi.android.tv.player.media.PlaySpec;
import com.github.catvod.net.OkHttp;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;
import com.github.catvod.utils.Crypto;
import com.fongmi.android.tv.webui.service.NativeAppService;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Run only on an isolated, empty emulator. No real subscription or external endpoints. */
public final class SubscriptionProbe extends Instrumentation {
    private static final String QUERY = "?a=1&a=2&token=secret%2B%3D&plus=x+y";
    private final CopyOnWriteArrayList<String> requests = new CopyOnWriteArrayList<>();
    private final CountDownLatch slowFeed = new CountDownLatch(1);
    private final CountDownLatch releaseFeed = new CountDownLatch(1);
    private String origin;
    private boolean offlineFixture;
    private boolean seedLocal;
    private boolean recoverLocal;
    private boolean autoNextLocal;
    private boolean guideLocal;
    private boolean gestureLocal;
    private NativeAppService service;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        if (!"true".equals(args.getString("isolated"))) throw new IllegalArgumentException("isolated emulator required");
        offlineFixture = "true".equals(args.getString("offlineFixture"));
        seedLocal = "true".equals(args.getString("seedLocal"));
        recoverLocal = "true".equals(args.getString("recoverLocal"));
        autoNextLocal = "true".equals(args.getString("autoNextLocal"));
        gestureLocal = "true".equals(args.getString("gestureLocal"));
        guideLocal = "true".equals(args.getString("guideLocal"));
        start();
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private void serve(ServerSocket server) {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                socket.setSoTimeout(5000);
                var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String first = reader.readLine();
                if (first == null) continue;
                String path = first.split(" ")[1];
                requests.add(path);
                while (true) {
                    String line = reader.readLine();
                    if (line == null || line.isEmpty()) break;
                }
                if (path.equals("/cancel")) {
                    slowFeed.countDown();
                    releaseFeed.await(15, TimeUnit.SECONDS);
                    continue;
                }
                String type = path.equals("/probe.js") || path.equals("/probe.py") ? "text/plain" : "application/json";
                byte[] body = fixture(path).getBytes(StandardCharsets.UTF_8);
                socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nContent-Length: "
                        + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                socket.getOutputStream().write(body);
            } catch (Exception failure) {
                if (!server.isClosed()) throw new AssertionError(failure);
            }
        }
    }

    private String fixture(String path) throws Exception {
        if (path.equals("/schedule.m3u")) {
            return "#EXTM3U tvg-url=\"" + origin + "/days/{date}\" catchup=\"append\" catchup-days=\"2\" "
                    + "catchup-source=\"?replay={utc}\"\n#EXTINF:-1 group-title=\"Guide\",Fixture\n"
                    + "http://127.0.0.1:18763/video.mp4?episode=9\n";
        }
        if (path.startsWith("/days/")) {
            String date = path.substring(6, 16);
            JSONObject item = new JSONObject().put("title", date).put("start", "00:00").put("end", "24:00");
            return new JSONObject().put("epg_data", new JSONArray().put(item)).toString();
        }
        if (path.startsWith("/live.m3u")) return "#EXTM3U\n#EXTINF:-1 group-title=\"Test\",Fixture\n" + origin + "/two.mp4\n";
        if (path.startsWith("/segment.ts")) return "local segment";
        if (path.equals("/clip.strm")) return "\uFEFF" + origin + "/two.mp4\r\n";
        if (path.equals("/guide")) return new JSONObject().put("date", LocalDate.now(ZoneOffset.UTC).toString())
                .put("epg_data", new JSONArray()).toString();
        if (path.equals("/probe.js")) {
            int attempt = java.util.Collections.frequency(requests, path);
            if (attempt == 1) return "<html>temporary error</html>";
            return "export default { init() {}, home() { return 'script-" + attempt + "'; }, destroy() {} };";
        }
        if (path.equals("/probe.py")) {
            return "class Spider:\n    def getDependence(self): return []\n    def init(self, ext): self.ext = ext\n"
                    + "    def homeContent(self, filtered): return {'name': self.ext}\n    def destroy(self): pass\n";
        }
        return response(path).toString();
    }

    private JSONObject response(String path) throws Exception {
        if (path.startsWith("/bad")) return new JSONObject().put("error", "unavailable");
        if (path.startsWith("/empty")) return new JSONObject().put("sites", new JSONArray()).put("count", 0);
        if (path.startsWith("/multi")) return new JSONObject().put("urls", new JSONArray()
                .put(new JSONObject().put("url", "/child1")).put(new JSONObject().put("url", "/child2")));
        if (!path.startsWith("/cms")) return new JSONObject().put("sites", new JSONArray().put(new JSONObject()
                .put("key", "shared").put("name", "test").put("type", 1).put("api", origin + "/cms" + path.split("\\?")[0])));
        String media = offlineFixture ? "http://127.0.0.1:18763/video.mp4" : origin + "/two.mp4";
        String title = path.contains("child2") ? "海岸来信 第二季" : "海岸来信";
        return new JSONObject().put("class", new JSONArray().put(new JSONObject().put("type_id", "42").put("type_name", "电影")))
                .put("page", 1).put("pagecount", 1).put("list", new JSONArray().put(new JSONObject()
                        .put("vod_name", title).put("vod_id", "item1").put("vod_pic", "../cover.jpg")
                        .put("vod_play_from", "first$$$second").put("vod_play_url", "1$" + origin + "/one.mp4$$$2$" + media)));
    }

    private JSONObject call(String action) throws Exception { return service.execute(action, new JSONObject()); }

    private int add(String path) throws Exception {
        JSONObject value = service.execute("subscription.add", new JSONObject().put("url", origin + path));
        check(!value.toString().contains("secret"), "credentials in subscription result");
        return value.getJSONObject("config").getInt("id");
    }

    private boolean scheduled() {
        var scheduler = getTargetContext().getSystemService(android.app.job.JobScheduler.class);
        return scheduler.getAllPendingJobs().stream().anyMatch(job ->
                job.getService().getClassName().endsWith(".api.ResourceUpdateJob"));
    }

    private void checkLegacyChild(int cid, JSONArray sites) throws Exception {
        String legacy = "search_" + Crypto.md5(origin + "/child2\0shared");
        String originalKey = legacy + AppDatabase.SYMBOL + "item1" + AppDatabase.SYMBOL + cid;
        String currentKey = sites.getJSONObject(1).getString("key") + AppDatabase.SYMBOL + "item1" + AppDatabase.SYMBOL + cid;
        String sibling = sites.getJSONObject(0).getString("key") + AppDatabase.SYMBOL + "item1" + AppDatabase.SYMBOL + cid;
        History history = new History();
        history.setCid(cid);
        history.setKey(originalKey);
        history.setPosition(12000);
        history.setDuration(90000);
        history.setVodName("海岸来信 第二季");
        history.save();
        Keep favorite = new Keep();
        favorite.setKey(originalKey);
        favorite.setType(0);
        favorite.setCid(cid);
        favorite.save();
        new Track(1, "legacy", "audio").key(originalKey).save();
        JSONObject detail = service.execute("detail.load", new JSONObject()
                .put("cid", cid).put("siteKey", legacy).put("vodId", "item1"));
        check(detail.getJSONObject("video").getString("title").endsWith("第二季"), "wrong child from legacy key");
        check(detail.getBoolean("favorite") && History.find(currentKey).getPosition() == 12000
                && Track.find(currentKey).size() == 1, "legacy record not found");
        check(Keep.find(sibling) == null && History.find(sibling) == null && Track.find(sibling).isEmpty(),
                "legacy data leaked into sibling repository");
        favorite.delete();
        history.delete();
    }

    private void verifyDownload(JSONObject video, JSONObject detail) throws Exception {
        JSONObject line = detail.getJSONArray("sources").getJSONObject(1);
        JSONObject episode = line.getJSONArray("episodes").getJSONObject(0);
        JSONObject id = new JSONObject().put("cid", video.getInt("cid"));
        JSONObject command = new JSONObject(id.toString())
                .put("siteKey", video.getString("siteKey")).put("vodId", video.getString("vodId"))
                .put("sourceId", line.getString("id")).put("episodeId", episode.getString("id"));
        JSONObject task = service.execute("offline.enqueue", command);
        check(!task.toString().contains("http:"), "task contains media URL");
        id.put("taskId", task.getString("taskId"));
        try {
            OfflineChecks.boundary(service, command, task);
            long until = SystemClock.elapsedRealtime() + 45000;
            while (SystemClock.elapsedRealtime() < until) {
                task = service.execute("offline.status", id);
                if (task.getString("state").matches("completed|failed|missing")) break;
                SystemClock.sleep(250);
            }
            check("completed".equals(task.getString("state")) && task.getLong("bytes") > 32,
                    "offline download state: " + task.optString("state"));
            check(service.offlineFile(id) != null, "completed file not available");
            check(service.execute("offline.list", new JSONObject().put("cid", video.getInt("cid")))
                    .getJSONArray("items").length() == 1, "wrong task count");
            try {
                service.execute("offline.delete", id);
                throw new AssertionError("deleted without confirmation");
            } catch (IllegalArgumentException expected) { /* required */ }
        } finally {
            if (service.execute("offline.status", id).getBoolean("canCancel")) {
                service.execute("offline.cancel", new JSONObject(id.toString()).put("confirm", true));
            }
            service.execute("offline.delete", id.put("confirm", true));
        }
    }

    private void checkVerification(int first) throws Exception {
        var request = new JSONObject().put("token", "slow").put("action", "subscription.edit")
                .put("id", first).put("url", origin + "/cancel");
        var pending = new FutureTask<>(() -> {
            try {
                service.execute("subscription.verify", request);
                return false;
            } catch (InterruptedException | java.io.IOException expected) {
                return true;
            }
        });
        new Thread(pending, "verify-cancel").start();
        try {
            check(slowFeed.await(10, TimeUnit.SECONDS), "verification did not reach fixture");
            check(service.execute("subscription.cancel", new JSONObject().put("token", "slow")).getBoolean("cancelled"),
                    "cancel blocked behind verification");
            check(pending.get(5, TimeUnit.SECONDS), "cancelled request completed");
        } finally {
            releaseFeed.countDown();
        }

        var add = new JSONObject().put("action", "subscription.add").put("token", "discard")
                .put("url", origin + "/unused" + QUERY);
        var verified = service.execute("subscription.verify", add);
        check(verified.getBoolean("verified") && !verified.toString().contains("secret"), "unsafe verification result");
        check(service.execute("subscription.cancel", add).getBoolean("cancelled"), "staged subscription not cancelled");
        try {
            service.execute("subscription.commit", add);
            throw new AssertionError("published cancelled subscription");
        } catch (IllegalArgumentException expected) { /* expired token */ }
        var list = call("subscription.list");
        check(list.getJSONArray("items").length() == 1 && list.getJSONObject("config").getInt("id") == first
                && (origin + "/first" + QUERY).equals(VodSubscriptions.require(first).getUrl()), "cancel changed subscription");
    }

    private void runChecks() throws Exception {
        JSONObject initial = call("bootstrap");
        check(initial.getBoolean("ready") && !initial.getBoolean("configured"), "expected clean bootstrap");
        check(call("subscription.list").getJSONArray("items").length() == 0, "use empty emulator");
        check(!call("resources.status").getBoolean("autoEnabled"), "scheduled a default subscription");
        check(!initial.getJSONObject("settings").has("preloadThreads"), "low level controls");
        int first = add("/first" + QUERY);
        check(scheduled(), "no periodic refresh after adding subscription");
        check(requests.get(0).equals("/first" + QUERY), "query was changed");
        JSONObject home = service.execute("home.load", new JSONObject().put("channel", "recommend"));
        check(home.getJSONArray("items").length() == 1 && home.getJSONArray("channels").length() == 2, "real categories");
        JSONObject video = home.getJSONArray("items").getJSONObject(0);
        check((origin + "/cover.jpg").equals(service.originalPicture(video.getString("pic"))), "relative CMS cover");
        JSONObject detail = service.execute("detail.load", video);
        check(detail.getJSONArray("sources").length() == 2, "detail sources");
        check(!detail.toString().contains(".mp4"), "raw episode URL returned to bridge");
        if (offlineFixture) verifyDownload(video, detail);
        video.put("selected", true);
        service.execute("favorites.set", video);
        JSONObject search = service.execute("search.start", new JSONObject().put("keyword", "海岸来信"));
        long until = SystemClock.elapsedRealtime() + 15000;
        while (!search.optBoolean("completed") && SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(80);
            search = service.execute("search.snapshot", search);
        }
        check(search.optBoolean("completed") && search.getJSONArray("items").length() > 0, "search result");
        try { add("/bad"); throw new AssertionError("accepted invalid feed"); }
        catch (java.io.IOException | IllegalArgumentException expected) { /* expected */ }
        check(call("bootstrap").getJSONObject("config").getInt("id") == first, "lost valid feed");
        checkVerification(first);
        var next = new JSONObject().put("token", "next").put("action", "subscription.add").put("url", origin + "/multi");
        service.execute("subscription.verify", next);
        int requestsBeforeCommit = requests.size();
        check(!service.execute("subscription.cancel", new JSONObject().put("token", "slow")).getBoolean("cancelled"),
                "old cancellation discarded newer verification");
        int second = service.execute("subscription.commit", next).getJSONObject("config").getInt("id");
        check(requests.size() == requestsBeforeCommit, "verification fetched twice");
        JSONObject secondConfig = call("bootstrap").getJSONObject("config");
        check(second != first && secondConfig.getJSONArray("sites").length() == 2, "child keys");
        check(call("favorites.list").getJSONArray("items").length() == 0, "mixed subscriptions");
        try { service.execute("detail.load", video); throw new AssertionError("accepted stale identity"); }
        catch (IllegalArgumentException expected) { /* expected */ }
        int before = requests.size();
        VodSubscriptions.reset();
        check(call("bootstrap").getJSONObject("config").getInt("id") == second && requests.size() == before, "cold snapshot");
        checkLegacyChild(second, secondConfig.getJSONArray("sites"));
        int empty = add("/empty");
        check(call("bootstrap").getJSONArray("channels").length() == 0, "empty feed fallback");
        service.execute("subscription.activate", new JSONObject().put("id", first));
        check(call("favorites.list").getJSONArray("items").length() == 1, "lost saved favorite");
        HistoryBackupChecks.run(first, second);
        service.execute("subscription.remove", new JSONObject().put("id", first));
        check(!scheduled(), "refresh still scheduled after removal");
        check(add("/first" + QUERY) == first, "re-added address lost its original identity");
        check(call("favorites.list").getJSONArray("items").length() == 1, "re-added address lost its favorites");
        video.put("selected", false);
        service.execute("favorites.set", video);
        for (int id : new int[]{empty, second, first}) service.execute("subscription.remove", new JSONObject().put("id", id));
        VodSubscriptions.reset();
        check(!call("bootstrap").getBoolean("configured"), "reactivated removed feed");
    }

    private void checkMediaSources() throws Exception {
        Channel channel = new Channel("fixture");
        channel.setEpg(origin + "/guide");
        LiveApi.getEpg(channel, ZoneOffset.UTC);
        LiveApi.getEpg(channel, ZoneOffset.UTC);
        check(java.util.Collections.frequency(requests, "/guide") == 1, "duplicate fixed URL guide request");
        Result stream = new Result();
        stream.setUrl(origin + "/clip.strm");
        check((origin + "/two.mp4").equals(Source.get().fetch(stream)), "STRM without filename");
    }

    private void checkLocalSubtitles() throws Exception {
        File directory = new File(getTargetContext().getCacheDir(), "subtitle-" + SystemClock.elapsedRealtimeNanos());
        check(directory.mkdir(), "subtitle fixture directory");
        var files = new java.util.ArrayList<File>();
        try {
            for (String name : new String[]{"sample video.mp4", "sample video.chs.ASS", "sample video.vtt",
                    "sample video.xml", "sample video 2.srt", "other.chs.srt"}) {
                File file = new File(directory, name);
                check(file.createNewFile(), "subtitle fixture file");
                files.add(file);
            }
            String video = android.net.Uri.fromFile(files.get(0)).toString();
            var subtitles = SiteApi.playerContent(SiteApi.PUSH, "", video).getSubs();
            check(subtitles.size() == 2, "unrelated subtitle or missing companion file");
            check(subtitles.stream().anyMatch(s -> s.getLang().equals("zh-Hans")
                    && s.getFormat().equals(androidx.media3.common.MimeTypes.TEXT_SSA)), "ASS language");
            check(subtitles.stream().anyMatch(s -> s.getFormat().equals(androidx.media3.common.MimeTypes.TEXT_VTT)), "VTT format");
        } finally {
            for (File file : files) file.delete();
            directory.delete();
        }
    }

    private void checkLiveTransport() throws Exception {
        Group favorites = Group.create("fixture", false);
        for (String suffix : new String[]{"?auth=first", "?auth=second", ""}) {
            Live live = new Live("probe", origin + "/live.m3u" + suffix);
            LiveParser.start(live);
            Channel channel = live.getGroups().get(0).getChannel().get(0);
            Result media = LiveApi.getUrl(channel);
            PlaySpec spec = PlaySpec.from(media, "fixture", androidx.media3.common.MediaMetadata.EMPTY);
            check(spec.requiresRepositoryNetwork() == !suffix.isEmpty(), "live engine routing");
            check(spec.getUrl().equals(origin + "/two.mp4") && !spec.getHeaders().containsKey("Authorization"),
                    "playlist credentials copied into a media item");
            var context = (MediaItemFactory.RequestContext) MediaItemFactory.from(spec).localConfiguration.tag;
            try (var response = OkHttp.newCall(OkHttp.forMedia(context.client(), spec.getUrl()), origin + "/segment.ts").execute()) {
                check(response.isSuccessful(), "live segment request");
                check(requests.get(requests.size() - 1).equals("/segment.ts" + suffix), "live segment credentials");
            }
            if (!suffix.isEmpty()) channel.setHeader(java.util.Map.of("Cookie", "test=" + suffix.substring(6)));
            favorites.add(channel);
        }
        Channel merged = favorites.getChannel().get(0);
        check(merged.getUrls().size() == 3 && "test=first".equals(merged.getHeaders().get("Cookie")), "first favorite line");
        merged.switchLine(true);
        check("test=second".equals(merged.getHeaders().get("Cookie")), "second favorite line");
        merged.switchLine(true);
        check(!merged.getHeaders().containsKey("Cookie") && !merged.result().requiresRepositoryNetwork(), "public favorite line");
        merged.setEpg(origin + "/days/{date}");
        new EpgLoader(merged, ZoneOffset.UTC).load();
        check(requests.get(requests.size() - 1).endsWith("?auth=first"), "merged guide borrowed another stream's authentication");

        Live playlist = new Live("fixture", origin + "/live.m3u");
        LiveParser.text(playlist, "#EXTM3U\n#EXTINF:-1 group-title=\"Test\" http-user-agent=\"one\",Fixture\n"
                + "#EXTHTTP:{\"Cookie\":\"private\"}\n" + origin + "/one.mp4\n"
                + "#EXTINF:-1 group-title=\"Test\" http-user-agent=\"two\",Fixture\n" + origin + "/two.mp4\n");
        Channel lines = playlist.getGroups().get(0).getChannel().get(0);
        check("private".equals(lines.getHeaders().get("Cookie")) && "one".equals(lines.getHeaders().get("User-Agent")),
                "first M3U line headers");
        lines.switchLine(true);
        check(!lines.getHeaders().containsKey("Cookie") && "two".equals(lines.getHeaders().get("User-Agent")),
                "M3U headers leaked across lines");
    }

    private void checkGuide() throws Exception {
        Live playlist = new Live("guide", origin + "/guide.m3u");
        playlist.setEpg(origin + "/days/{date}");
        LiveParser.text(playlist, "#EXTM3U catchup=\"append\" catchup-source=\"?start={utc}\" catchup-days=\"5\"\n"
                + "#EXTINF:-1 group-title=\"Test\" catchup-days=2,Fixture\n" + origin + "/one.mp4\n"
                + "#EXTINF:-1 group-title=\"Test\",Second catchup-days=9\n" + origin + "/two.mp4\n");
        var channels = playlist.getGroups().get(0).getChannel();
        Channel first = channels.get(0);
        check(first.getEpgHistoryDays() == 2 && channels.get(1).getEpgHistoryDays() == 5, "M3U catchup-days precedence");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        EpgLoader loader = new EpgLoader(first, ZoneOffset.UTC);
        int start = requests.size();
        var sizes = new java.util.ArrayList<Integer>();
        loader.load(() -> sizes.add(loader.getGuide().getList().size()));
        check(sizes.equals(java.util.List.of(1, 2, 3, 4)), "missing progressive guide updates " + sizes);
        check(requests.subList(start, requests.size()).equals(java.util.List.of("/days/" + today,
                "/days/" + today.minusDays(1), "/days/" + today.plusDays(1), "/days/" + today.minusDays(2))),
                "dated requests must start with the current day");
        var programs = loader.getGuide().getList();
        check(programs.get(0).getTitle().equals(today.minusDays(2).toString())
                && programs.get(3).getTitle().equals(today.plusDays(1).toString()), "guide is not chronological");
        check(first.getData(ZoneOffset.UTC).getList().size() == 1, "today view included unrelated days");
        loader.load();
        check(requests.size() == start + 4, "dated cache fetched twice");
        EpgLoader cancelled = new EpgLoader(channels.get(1), ZoneOffset.UTC);
        cancelled.load(cancelled::cancel);
        check(requests.size() == start + 5 && cancelled.getGuide().getList().size() == 1, "retired guide continued fetching");
    }

    private void checkPluginLifecycle() throws Exception {
        BaseLoader first = BaseLoader.get();
        String url = origin + "/probe.js";
        check(first.getSpider("js", url, "", "") instanceof SpiderNull, "invalid script accepted");
        Spider retry = first.getSpider("js", url, "", "");
        check("script-2".equals(retry.homeContent(false)), "script did not recover after invalid response");
        check(first.getSpider("js", url, "", "") == retry, "initialized twice");
        first.clear();
        check(first.getSpider("js", url, "", "") instanceof SpiderNull, "retired loader reused");
        BaseLoader next = BaseLoader.get();
        try {
            Spider fresh = next.getSpider("js", url, "", "");
            check("script-3".equals(fresh.homeContent(false)), "stale module after switching subscriptions");
            Spider python = next.getSpider("py", origin + "/probe.py", "local", "");
            check("local".equals(new JSONObject(python.homeContent(false)).getString("name")), "Python init");
        } finally {
            next.clear();
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try (ServerSocket server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))) {
            if (recoverLocal || autoNextLocal || gestureLocal) {
                new PlaybackRecoveryChecks(this, result).run(autoNextLocal, gestureLocal);
                result.putString("status", "PASS");
                status = Activity.RESULT_OK;
                return;
            }
            origin = "http://127.0.0.1:" + server.getLocalPort();
            new Thread(() -> serve(server), "subscription-fixture").start();
            runOnMainSync(() -> service = new NativeAppService(new Activity(), (name, value) -> {}));
            if (guideLocal) {
                var groups = service.execute("live.configure", new JSONObject().put("url", origin + "/schedule.m3u"));
                String groupId = groups.getJSONArray("items").getJSONObject(0).getString("id");
                var channels = service.execute("live.channels", new JSONObject().put("groupId", groupId));
                String id = channels.getJSONArray("items").getJSONObject(0).getString("id");
                new PlaybackRecoveryChecks(this, result).runGuide(service.liveChannel(id));
                result.putString("status", "PASS");
                status = Activity.RESULT_OK;
                return;
            }
            runChecks();
            checkMediaSources();
            checkLiveTransport();
            result.putBoolean("verifiedLiveTransport", true);
            checkGuide();
            result.putBoolean("verifiedProgressiveGuide", true);
            checkLocalSubtitles();
            result.putBoolean("verifiedLocalSubtitles", true);
            checkPluginLifecycle();
            result.putBoolean("verifiedPluginLifecycle", true);
            if (seedLocal) {
                JSONObject value = service.execute("subscription.add", new JSONObject().put("url", "http://127.0.0.1:18763/config"));
                result.putInt("localConfigId", value.getJSONObject("config").getInt("id"));
            }
            result.putString("status", "PASS");
            result.putInt("requests", requests.size());
            result.putBoolean("verifiedOfflineDownload", offlineFixture);
            status = Activity.RESULT_OK;
        } catch (Throwable problem) {
            result.putString("failure", android.util.Log.getStackTraceString(problem));
        } finally {
            if (service != null) service.close();
            finish(status, result);
        }
    }
}
