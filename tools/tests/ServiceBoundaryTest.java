package com.fongmi.android.tv.api.config;

import com.fongmi.android.tv.update.UpdateService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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
            JSONObject payload = new JSONObject().put("updateAvailable", true).put("versionCode", 604)
                    .put("versionName", "6.0.4").put("downloadUrl", "/candidate.apk")
                    .put("size", 512).put("sha256", "a".repeat(64));
            body.set(payload.toString());
            var result = UpdateService.check();
            check(result.url().equals(base + "/candidate.apk") && result.size() == 512, "relative download");
            check(query.get().contains("packageName=tv.fixture") && query.get().contains("flavor=leanback")
                    && query.get().contains("abis=armeabi-v7a") && query.get().contains("sdk=24")
                    && query.get().contains("versionCode=603"), "device parameters");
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
        System.out.println("PASS: local QR storage, optional authorization, disabled updates, isolated update requests");
    }
}
