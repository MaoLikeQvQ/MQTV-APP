package com.fongmi.android.tv.api.netdisk;

import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.api.config.UcAuthorization;
import com.fongmi.android.tv.api.config.VodConfig;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class WoggSpiderRegressionTest {
    private static String SHARE = "https://pan.quark.cn/s/woggfixture";
    private static final String DETAIL = "https://source.invalid/voddetail/fixture.html";
    private static boolean mixed;
    private record Event(int count, boolean complete, String error) { }
    public static void main(String[] args) throws Exception {
        boolean tv = "leanback".equals(System.getProperty("fixture.flavor", "mobile"));
        if (!WoggSpider.supports("csp_Wogg") || !WoggSpider.supports("csp_WoGGGuard")
                || !WoggSpider.supports("csp_WoggGuard") || WoggSpider.supports("csp_Custom"))
            throw new AssertionError("Incorrect WoGG routing");
        boolean uc = args.length > 1 && args[1].startsWith("uc");
        mixed = args.length > 1 && args[1].endsWith("mixed");
        if (uc) { UcAuthorization.use(Path.of(args[0])); SHARE = "https://drive.uc.cn/s/woggfixture"; }
        else QuarkAuthorization.use(Path.of(args[0]));
        WoggSpider spider = WoggSpider.get("fixture-site", "{\"siteUrl\":\"https://source.invalid/\"}");
        VodConfig.get().register("fixture-site", spider);
        List<Event> events = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch firstComplete = new CountDownLatch(1);
        try (AutoCloseable ignored = WoggSpider.observe((site, id, result, complete, error) -> {
            if (!site.equals("fixture-site") || !id.equals(DETAIL)) throw new AssertionError("Incorrect detail event identity");
            int count = result.getList().isEmpty() ? 0 : result.getVod().getFlags().stream().mapToInt(flag -> flag.getEpisodes().size()).sum();
            events.add(new Event(count, complete, error));
            if (complete) firstComplete.countDown();
        })) {
            CountDownLatch pageTwoRequested = new CountDownLatch(1), releasePageTwo = new CountDownLatch(1);
            OkHttpClient.route = request -> {
                if (request.url().host().equals("source.invalid")) return html(request);
                if (mixed && request.url().host().contains(uc ? "quark" : "uc")) throw new AssertionError("Unauthorized Quark must not be scanned");
                if (request.url().encodedPath().endsWith("/token")) return QuarkDriveRegressionTest.response(request, token());
                int page = Integer.parseInt(request.url().queryParameter("_page"));
                if (page == 2) { pageTwoRequested.countDown(); await(releasePageTwo); }
                return QuarkDriveRegressionTest.response(request, listing(page == 1 ? videos(1, 100) : videos(101, 1), 101));
            };
            var selection = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { return spider.detailContent(List.of(DETAIL)); }
                catch (Exception error) { throw new java.util.concurrent.CompletionException(error); }
            });
            if (!tv) assertCount(selection.get(3, TimeUnit.SECONDS), 100);
            if (!pageTwoRequested.await(3, TimeUnit.SECONDS)) throw new AssertionError("Background page 2 never started");
            if (!WoggSpider.isScanning("fixture-site", DETAIL)) throw new AssertionError("First-page result incorrectly marks scanning complete");
            if (events.stream().anyMatch(Event::complete)) throw new AssertionError("Terminal event emitted before remaining pages finish");
            if (tv && selection.isDone()) throw new AssertionError("TV received an incomplete directory");
            releasePageTwo.countDown();
            if (tv) assertCount(selection.get(3, TimeUnit.SECONDS), 101);
            if (!firstComplete.await(3, TimeUnit.SECONDS)) throw new AssertionError("Scan completion event missing");
            Event terminal = events.get(events.size() - 1);
            if (terminal.count != 101 || !terminal.complete || !terminal.error.isEmpty()) throw new AssertionError("Incorrect completed detail event: " + terminal);
            if (WoggSpider.isScanning("fixture-site", DETAIL)) throw new AssertionError("Completed scan remains registered");
        } finally { shutdown(); }
        System.out.println(tv ? "PASS TV WoGG waits for all 101 episodes including page 2"
                : "PASS WoGG returns page 1 while remaining pages scan, publishes stable detail identity and terminal state");
    }
    private static Response html(okhttp3.Request request) {
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("offline fixture")
                .body(ResponseBody.create(MediaType.parse("text/html"), (mixed ? "<a href='" + (SHARE.contains("drive.uc.cn") ? "https://pan.quark.cn/s/unavailable" : "https://drive.uc.cn/s/unavailable") + "'>unauthorized provider</a>" : "") + "<html><h1>Fixture film</h1><div class='vod_content'>Fixture synopsis</div><a href='" + SHARE + "'>share</a></html>")).build();
    }
    private static JSONObject token() { return new JSONObject().put("data", new JSONObject().put("stoken", "fixture-token")); }
    private static JSONArray videos(int first, int count) { JSONArray result = new JSONArray(); for (int i = first; i < first + count; i++) result.put(new JSONObject().put("fid", "file-" + i).put("file_name", i + ".mp4").put("category", "video")); return result; }
    private static JSONObject listing(JSONArray files, int total) { return new JSONObject().put("data", new JSONObject().put("list", files)).put("metadata", new JSONObject().put("_total", total)); }
    private static void assertCount(String body, int expected) { String episodes = new JSONObject(body).getJSONArray("list").getJSONObject(0).getString("vod_play_url"); if (episodes.split("#").length != expected) throw new AssertionError("Unexpected first-page episode count"); }
    private static void await(CountDownLatch latch) throws java.io.IOException { try { if (!latch.await(3, TimeUnit.SECONDS)) throw new java.io.IOException("fixture page wait timed out"); } catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException(); } }
    private static void shutdown() throws Exception { var field = WoggSpider.class.getDeclaredField("SCANS"); field.setAccessible(true); ((java.util.concurrent.ExecutorService) field.get(null)).shutdownNow(); }
}
