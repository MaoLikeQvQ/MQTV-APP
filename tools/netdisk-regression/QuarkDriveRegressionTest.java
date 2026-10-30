package com.fongmi.android.tv.api.netdisk;

import com.fongmi.android.tv.api.config.QuarkAuthorization;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.json.JSONArray;
import org.json.JSONObject;

/** Executes the real scanner/cache/player classes against explicit offline transport fixtures. */
public final class QuarkDriveRegressionTest {
    private static final String SHARE = "https://pan.quark.cn/s/fixture123";
    private static final List<List<String>> progress = new ArrayList<>();
    private static int requests;

    public static void main(String[] args) throws Exception {
        Path cache = Path.of(args[1]);
        QuarkAuthorization.use(cache);
        if (args[0].equals("resume")) { resume(Path.of(args[2])); return; }
        progressiveScan();
        List<String> complete = QuarkDrive.get().cachedEpisodes(SHARE);
        assertEquals(101, complete.size(), "complete snapshot size");
        assertEquals(progress.get(progress.size() - 1), complete, "cache preserves discovery order");
        prepareActivePlayback(complete.get(0));
        appendWithoutReordering(complete);
        List<String> updated = QuarkDrive.get().cachedEpisodes(SHARE);
        failedScanRetainsCompleteSnapshot(cache, updated);
        cancelledScanRetainsCompleteSnapshot(cache, updated);
        lastPageCancellationRetainsCompleteSnapshot(cache, updated);
        failedWriteRetainsCompleteSnapshot(cache, updated);
        interleavedSnapshotsRetainBothAppends(cache);
        selectedOnlySnapshotRestoresWithoutNetwork(cache);
        assertEquals(1, QuarkMediaProxy.starts, "background scans must not restart active playback");
        assertEquals(0, QuarkMediaProxy.stops, "background scans must not stop active playback");
        Files.writeString(Path.of(args[2]), updated.get(0).split("\\$", 2)[1]);
        System.out.println("PASS progressive pages, ordered merge, failure/cancellation/write retention and active playback isolation");
    }

    private static void prepareActivePlayback(String episode) throws Exception {
        OkHttpClient.route = request -> {
            if (!request.url().encodedPath().endsWith("/file/v2/play")) throw new AssertionError("Unexpected request while preparing fixture playback");
            return response(request, new JSONObject().put("data", new JSONObject().put("video_list", new JSONArray().put(new JSONObject().put("video_info", new JSONObject().put("url", "https://media.invalid/fixture.mp4"))))));
        };
        assertEquals("http://127.0.0.1:1/fixture-media", QuarkDrive.get().play(identity(episode)), "selected playback starts before background refresh");
    }

    private static void progressiveScan() throws Exception {
        progress.clear(); requests = 0;
        OkHttpClient.route = request -> {
            requests++;
            if (request.url().encodedPath().endsWith("/token")) return response(request, token());
            int page = page(request);
            if (page == 2 && (progress.isEmpty() || progress.get(0).size() != 100)) throw new AssertionError("page 1 must publish before page 2 is requested");
            return response(request, listing(page == 1 ? videos(1, 100) : videos(101, 1), 101));
        };
        List<String> result = QuarkDrive.get().episodes(SHARE, value -> progress.add(List.copyOf(value)));
        assertEquals(3, requests, "token plus two pages only");
        assertEquals(List.of(100, 101), progress.stream().map(List::size).toList(), "incremental page sizes");
        assertEquals(101, result.size(), "final scan size");
        assertEquals(1, QuarkAuthorization.writes, "complete scan persists once");
        if (!result.get(0).startsWith("01.mp4$quark-native:")) throw new AssertionError("published names must be filenames");
    }

    private static void appendWithoutReordering(List<String> previous) throws Exception {
        OkHttpClient.route = request -> {
            if (request.url().encodedPath().endsWith("/token")) return response(request, token());
            return response(request, listing(new JSONArray().put(video(102)).put(video(1).put("file_name", "01 updated.mp4")), 2));
        };
        List<String> updated = QuarkDrive.get().episodes(SHARE, ignored -> {});
        assertEquals(102, updated.size(), "unseen files append without dropping missing old files");
        for (int index = 0; index < previous.size(); index++) assertEquals(identity(previous.get(index)), identity(updated.get(index)), "existing ordinal " + index);
        if (!updated.get(0).startsWith("01 updated.mp4$")) throw new AssertionError("existing metadata must refresh in place");
        if (!updated.get(101).startsWith("102.mp4$")) throw new AssertionError("new file must append at the end");
    }

    private static void failedScanRetainsCompleteSnapshot(Path cache, List<String> expected) throws Exception {
        String before = Files.readString(cache);
        progress.clear();
        OkHttpClient.route = request -> {
            if (request.url().encodedPath().endsWith("/token")) return response(request, token());
            if (page(request) == 2) throw new IOException("fixture page 2 failed");
            return response(request, listing(videos(201, 100), 101));
        };
        expectIOException(() -> QuarkDrive.get().episodes(SHARE, value -> progress.add(List.copyOf(value))));
        if (progress.size() < 2 || progress.get(1).size() <= expected.size()) throw new AssertionError("partial page must be usable before a later failure");
        assertEquals(before, Files.readString(cache), "failed scan must not overwrite complete disk snapshot");
        assertEquals(expected, QuarkDrive.get().cachedEpisodes(SHARE), "failed scan keeps complete reusable list");
    }

    private static void cancelledScanRetainsCompleteSnapshot(Path cache, List<String> expected) throws Exception {
        String before = Files.readString(cache);
        OkHttpClient.route = request -> request.url().encodedPath().endsWith("/token")
                ? response(request, token()) : response(request, listing(videos(401, 100), 101));
        try {
            expectIOException(() -> QuarkDrive.get().episodes(SHARE, value -> { if (value.size() > expected.size()) Thread.currentThread().interrupt(); }));
        } finally { Thread.interrupted(); }
        assertEquals(before, Files.readString(cache), "cancelled scan must not overwrite complete disk snapshot");
        assertEquals(expected, QuarkDrive.get().cachedEpisodes(SHARE), "cancelled scan keeps complete reusable list");
    }

    private static void failedWriteRetainsCompleteSnapshot(Path cache, List<String> expected) throws Exception {
        String before = Files.readString(cache);
        OkHttpClient.route = request -> request.url().encodedPath().endsWith("/token")
                ? response(request, token()) : response(request, listing(videos(601, 1), 1));
        QuarkAuthorization.failWrites = true;
        try { expectIOException(() -> QuarkDrive.get().episodes(SHARE, ignored -> {})); }
        finally { QuarkAuthorization.failWrites = false; }
        assertEquals(before, Files.readString(cache), "failed persistence keeps previous bytes");
        assertEquals(expected, QuarkDrive.get().cachedEpisodes(SHARE), "failed persistence keeps previous cache value");
    }

    private static void lastPageCancellationRetainsCompleteSnapshot(Path cache, List<String> expected) throws Exception {
        String before = Files.readString(cache);
        OkHttpClient.route = request -> request.url().encodedPath().endsWith("/token")
                ? response(request, token()) : response(request, listing(videos(801, 1), 1));
        try {
            expectIOException(() -> QuarkDrive.get().episodes(SHARE, value -> { if (value.size() > expected.size()) Thread.currentThread().interrupt(); }));
        } finally { Thread.interrupted(); }
        assertEquals(before, Files.readString(cache), "cancellation from final page callback must not commit a complete snapshot");
        assertEquals(expected, QuarkDrive.get().cachedEpisodes(SHARE), "last-page cancellation keeps old snapshot");
    }

    private static void interleavedSnapshotsRetainBothAppends(Path cache) throws Exception {
        String key = "share:interleaved-scans-fixture";
        JSONObject seed = new JSONObject().put("account", "fixture-account")
                .put("order", new JSONArray().put("base"))
                .put("episodes", new JSONObject().put("base", cachedEpisode("base", "original.mp4")));
        QuarkPlaybackCache.put(key, seed);
        // Both scans start from the same old snapshot before either can commit.
        JSONObject scanA = QuarkPlaybackCache.get(key);
        JSONObject scanB = QuarkPlaybackCache.get(key);
        scanA.getJSONArray("order").put("scan-a");
        scanA.getJSONObject("episodes").put("scan-a", cachedEpisode("scan-a", "from A.mp4"));
        scanA.getJSONObject("episodes").put("base", cachedEpisode("base", "updated by A.mp4"));
        QuarkPlaybackCache.put(key, scanA);
        scanB.getJSONArray("order").put("scan-b");
        scanB.getJSONObject("episodes").put("scan-b", cachedEpisode("scan-b", "from B.mp4"));
        scanB.getJSONObject("episodes").put("base", cachedEpisode("base", "updated by B.mp4"));
        // B commits later without having observed A's appended file.
        QuarkPlaybackCache.put(key, scanB);
        assertInterleavedSnapshot(QuarkPlaybackCache.get(key));
        // Recreate the storage owner so the assertion also covers serialized disk state.
        QuarkAuthorization.use(cache);
        assertInterleavedSnapshot(QuarkPlaybackCache.get(key));
        System.out.println("PASS two stale share snapshots preserve both appends, stable order and latest metadata across reload");
    }

    private static JSONObject cachedEpisode(String fid, String name) {
        return new JSONObject().put("account", "fixture-account").put("share", SHARE).put("passcode", "")
                .put("parent", "0").put("page", 1).put("fid", fid).put("name", name);
    }

    private static void selectedOnlySnapshotRestoresWithoutNetwork(Path originalCache) throws Exception {
        Path selectedCache = originalCache.resolveSibling("selected-only-cache.json");
        String share = "https://pan.quark.cn/s/selectedonly123";
        String id = com.github.catvod.utils.Crypto.md5("fixture-account\u0000" + share + "\u0000nested-folder\u0000last-watched-file");
        String shareKey = "share:" + com.github.catvod.utils.Crypto.md5("fixture-account\u0000" + share);
        try {
            QuarkAuthorization.use(selectedCache);
            JSONObject episode = cachedEpisode("last-watched-file", "previously selected 37.mp4")
                    .put("share", share).put("parent", "nested-folder").put("page", 3);
            QuarkPlaybackCache.put("selected:" + id, new JSONObject().put("account", "fixture-account")
                    .put("episodes", new JSONObject().put(id, episode)));
            // Force a fresh owner read: no complete share snapshot has ever existed here.
            QuarkAuthorization.use(selectedCache);
            assertEquals(null, QuarkPlaybackCache.get(shareKey), "selected-only fixture has no complete directory snapshot");
            OkHttpClient.route = request -> { throw new AssertionError("Restoring a selected-only cache must not request the network"); };
            assertEquals(List.of("previously selected 37.mp4$quark-native:" + id), QuarkDrive.get().cachedEpisodes(share),
                    "last watched episode is available before its directory is scanned again");
            assertEquals(null, QuarkPlaybackCache.get(shareKey), "selected-only recovery does not fabricate a complete directory");
        } finally {
            Files.deleteIfExists(selectedCache);
            QuarkAuthorization.use(originalCache);
        }
        System.out.println("PASS selected-only snapshot restores last watched episode without a complete share cache or network");
    }

    private static void assertInterleavedSnapshot(JSONObject snapshot) {
        assertEquals("[\"base\",\"scan-a\",\"scan-b\"]", snapshot.getJSONArray("order").toString(), "later stale snapshot retains committed append ordering");
        JSONObject episodes = snapshot.getJSONObject("episodes");
        assertEquals(3, episodes.length(), "both scanner additions survive");
        assertEquals("updated by B.mp4", episodes.getJSONObject("base").getString("name"), "incoming metadata updates existing ordinal");
        assertEquals("from A.mp4", episodes.getJSONObject("scan-a").getString("name"), "earlier scanner append survives later stale commit");
        assertEquals("from B.mp4", episodes.getJSONObject("scan-b").getString("name"), "later scanner append persists");
    }

    private static void resume(Path identity) throws Exception {
        requests = 0;
        OkHttpClient.route = request -> {
            requests++;
            if (!request.url().encodedPath().endsWith("/file/v2/play")) throw new AssertionError("restart must recover cached ID without rescanning or transferring");
            return response(request, new JSONObject().put("data", new JSONObject().put("video_list", new JSONArray().put(new JSONObject().put("video_info", new JSONObject().put("url", "https://media.invalid/fixture.mp4"))))));
        };
        String url = QuarkDrive.get().play(Files.readString(identity));
        assertEquals("http://127.0.0.1:1/fixture-media", url, "restored file opens proxy");
        assertEquals(1, requests, "restart resolves just the selected media");
        assertEquals(1, QuarkMediaProxy.starts, "restart starts a single playback session");
        System.out.println("PASS separate JVM restart restores stable episode ID without rescanning");
    }

    static Response response(Request request, JSONObject body) {
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("offline fixture")
                .body(ResponseBody.create(MediaType.parse("application/json"), body.toString())).build();
    }
    private static JSONObject token() { return new JSONObject().put("data", new JSONObject().put("stoken", "fixture-token")); }
    private static JSONObject video(int number) { return new JSONObject().put("fid", "fid-" + number).put("file_name", String.format("%02d.mp4", number)).put("category", "video"); }
    private static JSONArray videos(int first, int count) { JSONArray files = new JSONArray(); for (int i = first; i < first + count; i++) files.put(video(i)); return files; }
    private static JSONObject listing(JSONArray files, int total) { return new JSONObject().put("data", new JSONObject().put("list", files)).put("metadata", new JSONObject().put("_total", total)); }
    private static int page(Request request) { return Integer.parseInt(request.url().queryParameter("_page")); }
    private static String identity(String episode) { return episode.split("\\$", 2)[1]; }
    private interface Throwing { void run() throws Exception; }
    private static void expectIOException(Throwing action) throws Exception { try { action.run(); throw new AssertionError("Expected IOException"); } catch (IOException expected) { } }
    private static void assertEquals(Object expected, Object actual, String message) { if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(message + ": expected " + expected + "; actual " + actual); }
}
