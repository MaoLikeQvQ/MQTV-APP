package com.fongmi.android.tv.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.db.AppDatabase;
import com.github.catvod.utils.Crypto;
import com.fongmi.android.tv.webui.service.NativeAppService;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.CopyOnWriteArrayList;

/** Run only on an isolated, empty emulator. No real subscription or external endpoints. */
public final class SubscriptionProbe extends Instrumentation {
    private static final String QUERY = "?a=1&a=2&token=secret%2B%3D&plus=x+y";
    private final CopyOnWriteArrayList<String> requests = new CopyOnWriteArrayList<>();
    private String origin;
    private boolean offlineFixture;
    private boolean seedLocal;
    private boolean recoverLocal;
    private NativeAppService service;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        if (!"true".equals(args.getString("isolated"))) throw new IllegalArgumentException("isolated emulator required");
        offlineFixture = "true".equals(args.getString("offlineFixture"));
        seedLocal = "true".equals(args.getString("seedLocal"));
        recoverLocal = "true".equals(args.getString("recoverLocal"));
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
                String json = response(path).toString();
                byte[] body = json.getBytes(StandardCharsets.UTF_8);
                socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                        + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                socket.getOutputStream().write(body);
            } catch (Exception failure) {
                if (!server.isClosed()) throw new AssertionError(failure);
            }
        }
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
        return new JSONObject().put("class", new JSONArray().put(new JSONObject().put("type_id", "42").put("type_name", "纪录片")))
                .put("page", 1).put("pagecount", 1).put("list", new JSONArray().put(new JSONObject()
                        .put("vod_name", title).put("vod_id", "item1").put("vod_pic", origin + "/cover.jpg")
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
        int second = add("/multi");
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

    @Override public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try (ServerSocket server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))) {
            if (recoverLocal) {
                new PlaybackRecoveryChecks(this, result).run();
                result.putString("status", "PASS");
                status = Activity.RESULT_OK;
                return;
            }
            origin = "http://127.0.0.1:" + server.getLocalPort();
            new Thread(() -> serve(server), "subscription-fixture").start();
            runOnMainSync(() -> service = new NativeAppService(new Activity(), (name, value) -> {}));
            runChecks();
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
