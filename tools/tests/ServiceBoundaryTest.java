package com.fongmi.android.tv.api.config;

import com.fongmi.android.tv.update.UpdateService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ServiceBoundaryTest {
    private static void check(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }

    private static void rejectUpdate() throws Exception {
        try { UpdateService.check(); }
        catch (IOException expected) { return; }
        throw new AssertionError("unsafe update accepted");
    }

    private static JSONObject release(String tag) throws Exception {
        String version = tag.startsWith("v") ? tag.substring(1) : tag;
        JSONArray assets = new JSONArray();
        for (String device : new String[]{"Phone", "Tablet", "TV"}) {
            String name = "MQTV-" + device + "-" + version + ".apk";
            assets.put(new JSONObject().put("name", name).put("state", "uploaded").put("size", 512)
                    .put("digest", "sha256:" + "a".repeat(64))
                    .put("browser_download_url", "https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/" + tag + "/" + name));
        }
        return new JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", false)
                .put("body", "更新说明").put("assets", assets);
    }

    private static void rejectGitHub(JSONObject release) throws Exception {
        try { UpdateService.githubRelease(release, "Phone"); }
        catch (IOException expected) { return; }
        throw new AssertionError("accepted invalid GitHub release");
    }

    private static void githubReleases() throws Exception {
        System.setProperty("fixture.update", UpdateService.GITHUB_LATEST);
        check(UpdateService.enabled() && UpdateService.githubEnabled(), "GitHub source disabled");
        for (String device : new String[]{"Phone", "Tablet", "TV"}) {
            var offer = UpdateService.githubRelease(release("v7.0.1"), device);
            check(offer.code() == 701 && offer.version().equals("7.0.1") && offer.notes().equals("更新说明")
                    && offer.hash().equals("a".repeat(64)) && offer.size() == 512
                    && offer.url().endsWith("/v7.0.1/MQTV-" + device + "-7.0.1.apk"), "wrong GitHub offer " + device);
        }
        check(UpdateService.githubRelease(release("7.1.2"), "TV").code() == 712, "plain version tag");
        check(UpdateService.githubRelease(release("7.0.0"), "TV") == null, "current release");
        check(UpdateService.githubRelease(release("v6.0.3"), "TV") == null, "older release");
        for (String key : new String[]{"draft", "prerelease"})
            check(UpdateService.githubRelease(release("v7.0.1").put(key, true), "TV") == null, key);
        JSONObject update = release("v7.0.1");
        String name = "MQTV-Phone-7.0.1-from-700.mqd";
        JSONObject patch = new JSONObject().put("name", name).put("state", "uploaded").put("size", 128)
                .put("digest", "sha256:" + "b".repeat(64))
                .put("browser_download_url", "https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.1/" + name);
        update.getJSONArray("assets").put(patch);
        var matched = UpdateService.githubRelease(update, "Phone");
        check(matched.delta().size() == 128 && matched.size() == 512, "delta and full fallback");
        check(UpdateService.githubRelease(update, "TV").delta() == null, "wrong device");
        patch.put("size", 512);
        check(UpdateService.githubRelease(update, "Phone").delta() == null, "no savings");
        patch.put("size", 128).put("browser_download_url", "https://example.com/" + name);
        check(UpdateService.githubRelease(update, "Phone").delta() == null, "foreign delta");
        rejectGitHub(release("v7.0.10"));
        rejectGitHub(release("v7.0.1").put("assets", new JSONArray()));
        for (String key : new String[]{"name", "state", "digest", "browser_download_url", "size"}) {
            JSONObject invalid = release("7.0.1");
            invalid.getJSONArray("assets").getJSONObject(0).put(key, "invalid");
            rejectGitHub(invalid);
        }
        JSONObject oversized = release("7.0.1");
        oversized.getJSONArray("assets").getJSONObject(0).put("size", 501L * 1024 * 1024);
        rejectGitHub(oversized);
    }

    private static void authorization(String provider, String originalStorage) throws Exception {
        var local = ServiceEndpoint.authorization(provider, "", "");
        check(local.url().isEmpty() && originalStorage.equals(local.storageId()), "lost original QR file identity");
        try {
            ServiceEndpoint.requireAuthorization(local.url(), true);
            throw new AssertionError("unconfigured authorization should be disabled");
        } catch (IOException expected) {
            check(expected.getMessage().contains("扫码"), "missing local login guidance");
        }
        var managed = ServiceEndpoint.authorization(provider, "https://auth.example/", "");
        check(managed.url().equals("https://auth.example/api/authorizations/" + provider), "wrong endpoint");
        check(local.storageId().equals(managed.storageId()), "enabling codes changed storage");
        String override = "https://override.example/" + provider;
        var explicit = ServiceEndpoint.authorization(provider, "https://auth.example", override);
        check(override.equals(explicit.url()) && override.equals(explicit.storageId()), "lost explicit backend file identity");
        ServiceEndpoint.requireAuthorization(explicit.url(), false);
    }

    public static void main(String[] args) throws Exception {
        authorization("quark", "https://pan.quark.cn/local-authorization");
        authorization("uc", "https://drive.uc.cn/local-authorization");
        for (String invalid : new String[]{"", "file:///updates", "https://name@update.example",
                "https://update.example/#frag", "http://auth.example", "http://127.0.0.1:9020/"})
            check(!ServiceEndpoint.enabled(invalid, false), "invalid release address accepted");
        check(!UpdateService.enabled(), "empty update configuration");
        rejectUpdate();
        githubReleases();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> query = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        server.createContext("/api/update", request -> {
            calls.incrementAndGet();
            query.set(request.getRequestURI().getRawQuery());
            byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(200, bytes.length);
            try (var output = request.getResponseBody()) { output.write(bytes); }
        });
        server.createContext("/redirect", request -> {
            request.getResponseHeaders().add("Location", "/api/update");
            request.sendResponseHeaders(302, -1);
            request.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            System.setProperty("fixture.update", base + "/api/update");
            JSONObject payload = new JSONObject().put("updateAvailable", true).put("versionCode", 701)
                    .put("versionName", "7.0.1").put("downloadUrl", "/candidate.apk")
                    .put("size", 512).put("sha256", "a".repeat(64));
            body.set(payload.toString());
            var result = UpdateService.check();
            check(result.url().equals(base + "/candidate.apk") && result.size() == 512, "relative download");
            check(query.get().contains("packageName=tv.fixture") && query.get().contains("flavor=leanback")
                    && query.get().contains("abis=armeabi-v7a") && query.get().contains("sdk=24")
                    && query.get().contains("versionCode=700"), "device parameters");
            body.set(payload.put("sha256", "malformed").toString());
            rejectUpdate();
            body.set(payload.put("sha256", "a".repeat(64)).put("downloadUrl", "file:///unsafe.apk").toString());
            rejectUpdate();
            body.set(payload.put("updateAvailable", false).toString());
            check(UpdateService.check() == null, "no update");
            System.setProperty("fixture.update", base + "/redirect");
            rejectUpdate();
            check(calls.get() == 4, "unexpected redirect");
        } finally { server.stop(0); }
        System.out.println("PASS: local QR storage, optional authorization, disabled updates, GitHub releases, isolated update requests");
    }
}
