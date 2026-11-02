package com.fongmi.android.tv.api.netdisk;

import com.fongmi.android.tv.api.config.UcAuthorization;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Actual UC scanning, cache and player flow against an offline transport. */
public final class UcDriveRegressionTest {
    private static final String SHARE = "https://drive.uc.cn/s/ucfixture?pwd=abcd";
    private static int saves, downloads;

    public static void main(String[] args) throws Exception {
        Path cache = Path.of(args[0]);
        UcAuthorization.use(cache);
        List<Integer> progress = new ArrayList<>();
        OkHttpClient.route = request -> {
            checkRequest(request);
            if (request.url().encodedPath().endsWith("/token")) {
                if (!body(request).getString("passcode").equals("abcd")) throw new AssertionError("Passcode lost");
                return response(request, new JSONObject().put("data", new JSONObject().put("stoken", "artificial-token")));
            }
            int page = Integer.parseInt(request.url().queryParameter("_page"));
            if (page == 2 && !progress.equals(List.of(100))) throw new AssertionError("UC first page not published before next request");
            JSONArray files = new JSONArray();
            for (int i = page == 1 ? 1 : 101; i <= (page == 1 ? 100 : 101); i++) files.put(video(i));
            return response(request, listing(files, 101));
        };
        List<String> episodes = UcDrive.get().episodes(SHARE, items -> progress.add(items.size()));
        equal(List.of(100, 101), progress, "progressive pages");
        equal(101, episodes.size(), "UC final size");
        String snapshot = Files.readString(cache);
        OkHttpClient.route = request -> {
            checkRequest(request);
            if (request.url().encodedPath().endsWith("/token")) return response(request, new JSONObject().put("data", new JSONObject().put("stoken", "artificial-token")));
            throw new IOException("artificial scan failure");
        };
        try { UcDrive.get().episodes(SHARE); throw new AssertionError("Failure swallowed"); }
        catch (IOException expected) { }
        equal(snapshot, Files.readString(cache), "failed scan retains complete snapshot");
        OkHttpClient.route = UcDriveRegressionTest::playRoute;
        String id = episodes.get(0).split("\\$", 2)[1];
        equal("http://127.0.0.1:1/fixture-media", UcDrive.get().play(id), "UC playback proxy");
        UcDrive.get().play(id);
        equal(1, saves, "only selected file transferred once");
        equal(2, downloads, "each playback refreshes download URL");
        if (!UcAuthorization.cookie.contains("__puus=artificial")) throw new AssertionError("Refreshed download cookie not saved");
        try { UcDrive.shareId("https://pan.quark.cn/s/ucfixture"); throw new AssertionError("Wrong provider accepted"); }
        catch (IOException expected) { }
        System.out.println("PASS UC progressive scan, failed-cache retention, selected transfer reuse, download headers and proxy dispatch");
    }

    private static Response playRoute(Request request) throws IOException {
        checkRequest(request);
        String path = request.url().encodedPath();
        if (path.endsWith("/token")) return response(request, new JSONObject().put("data", new JSONObject().put("stoken", "artificial-token")));
        if (path.endsWith("/detail")) return response(request, listing(new JSONArray().put(video(1)), 1));
        if (path.endsWith("/file/sort")) return response(request, listing(new JSONArray().put(new JSONObject().put("fid", "folder").put("file_name", "MQTV").put("dir", true)), 1));
        if (path.endsWith("/save")) {
            JSONObject body = body(request);
            equal("uc-file-1", body.getJSONArray("fid_list").getString(0), "selected fid");
            equal(1, body.getJSONArray("fid_list").length(), "single file transfer");
            saves++;
            return response(request, new JSONObject().put("data", new JSONObject().put("task_id", "artificial-task")));
        }
        if (path.endsWith("/task")) return response(request, new JSONObject().put("data", new JSONObject().put("status", 2).put("save_as", new JSONObject().put("save_as_top_fids", new JSONArray().put("saved-file")))));
        if (path.endsWith("/member")) return response(request, new JSONObject().put("data", new JSONObject())).newBuilder().addHeader("Set-Cookie", "__puus=artificial; Path=/; Secure").build();
        if (path.endsWith("/file/download")) {
            equal("saved-file", body(request).getJSONArray("fids").getString(0), "saved file download");
            if (!request.header("Cookie").contains("__puus=artificial")) throw new AssertionError("Download missed refreshed session cookie");
            downloads++;
            return response(request, new JSONObject().put("data", new JSONArray().put(new JSONObject().put("download_url", "https://media.invalid/fixture.mp4"))));
        }
        throw new AssertionError("Unexpected UC route " + path);
    }

    private static void checkRequest(Request request) {
        equal("pc-api.uc.cn", request.url().host(), "UC API host");
        equal("UCBrowser", request.url().queryParameter("pr"), "UC pr");
        equal("https://drive.uc.cn/", request.header("Referer"), "UC referer");
        if (!request.header("User-Agent").contains("uc-cloud-drive/")) throw new AssertionError("Missing UC client UA");
    }
    private static JSONObject body(Request request) throws IOException { var buffer = new okio.Buffer(); request.body().writeTo(buffer); return new JSONObject(buffer.readUtf8()); }
    private static Response response(Request request, JSONObject body) { return QuarkDriveRegressionTest.response(request, body); }
    private static JSONObject video(int i) { return new JSONObject().put("fid", "uc-file-" + i).put("file_name", i + ".mp4").put("category", 1).put("share_fid_token", "artificial-file-token"); }
    private static JSONObject listing(JSONArray files, int count) { return new JSONObject().put("data", new JSONObject().put("list", files)).put("metadata", new JSONObject().put("_total", count)); }
    private static void equal(Object expected, Object actual, String description) { if (!expected.equals(actual)) throw new AssertionError(description + ": " + actual); }
}
