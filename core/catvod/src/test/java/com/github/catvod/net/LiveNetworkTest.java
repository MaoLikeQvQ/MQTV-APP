package com.github.catvod.net;

import com.github.catvod.bean.Header;
import com.google.gson.JsonObject;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static org.junit.Assert.*;

public class LiveNetworkTest {
    private record Seen(String path, String authorization, String cookie, String custom) {}

    private final List<Seen> seen = new CopyOnWriteArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ServerSocket server;
    private String origin;
    private String other;

    @Before public void setUp() throws IOException {
        server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        origin = "http://127.0.0.1:" + server.getLocalPort();
        other = "http://cdn.example:" + server.getLocalPort();
        worker.execute(() -> {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    record(socket);
                } catch (IOException error) {
                    if (!server.isClosed()) throw new AssertionError(error);
                }
            }
        });
    }

    @After public void stop() throws IOException {
        if (server != null) server.close();
        worker.shutdownNow();
    }

    private void record(Socket socket) throws IOException {
        socket.setSoTimeout(3000);
        var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
        String target = reader.readLine().split(" ")[1];
        String path = target.split("\\?", 2)[0];
        var headers = new java.util.TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        String line;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
            String[] entry = line.split(":", 2);
            headers.put(entry[0], entry[1].trim());
        }
        seen.add(new Seen(target, headers.get("Authorization"), headers.get("Cookie"), headers.get("X-Source")));
        String status;
        if (path.equals("/away") || path.equals("/next")) {
            status = "302 Found\r\nLocation: " + (path.equals("/away") ? other : origin) + "/child";
        } else if (path.equals("/digest") && !headers.getOrDefault("Authorization", "").startsWith("Digest ")) {
            status = "401 Unauthorized\r\nWWW-Authenticate: Digest realm=\"fixture\", nonce=\"abc\", qop=\"auth\"";
        } else status = path.equals("/error") ? "403 Forbidden" : "200 OK";
        socket.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
    }

    private OkHttpClient local(LiveNetwork network) {
        return network.client().newBuilder().proxy(Proxy.NO_PROXY)
                .dns(host -> List.of(InetAddress.getByName("127.0.0.1"))).build();
    }

    private LiveNetwork capture(Request request) throws Exception {
        LiveNetwork network = LiveNetwork.direct();
        try (Response response = local(network).newCall(request).execute()) {
            return network.capture(request, response);
        }
    }

    private void get(LiveNetwork network, String url) throws Exception {
        try (Response response = local(network).newCall(new Request.Builder().url(url).build()).execute()) {
            assertEquals(200, response.code());
        }
    }

    @Test public void credentialsDoNotEscapeAcrossRedirectsOrFeedSwitches() throws Exception {
        LiveNetwork network = capture(new Request.Builder().url(origin + "/list")
                .header("Authorization", "Bearer source").header("Cookie", "session=1").build());
        assertTrue(network.requiresScopedTransport());
        get(network, origin + "/next");
        assertEquals(new Seen("/child", "Bearer source", "session=1", null), seen.get(2));
        get(network, origin + "/away");
        assertEquals(new Seen("/child", null, null, null), seen.get(4));
        get(network, other + "/segment");
        get(LiveNetwork.direct(), origin + "/segment");
        for (Seen item : seen.subList(5, 7)) assertEquals(new Seen("/segment", null, null, null), item);
        assertFalse(capture(new Request.Builder().url(origin + "/away?auth=a").build()).requiresScopedTransport());
        assertFalse(capture(new Request.Builder().url(origin + "/error?auth=b").build()).requiresScopedTransport());
    }

    @Test public void tokensAndChannelOverridesAreScopedPerSource() throws Exception {
        LiveNetwork a = capture(new Request.Builder().url(origin + "/list?auth=a%2Bb").build());
        LiveNetwork b = capture(new Request.Builder().url(origin + "/list?auth=b").build());
        get(a, origin + "/next");
        get(b, origin + "/child");
        get(a, origin + "/child?auth=override");
        get(a.forChannel(origin + "/master?auth=stream"), origin + "/segment");
        get(a, other + "/segment");
        get(LiveNetwork.direct(), origin + "/segment");
        assertEquals(List.of("/next?auth=a%2Bb", "/child?auth=a%2Bb", "/child?auth=b", "/child?auth=override",
                "/segment?auth=stream", "/segment", "/segment"), seen.subList(2, seen.size()).stream().map(Seen::path).toList());
    }

    @Test public void urlCredentialsSurviveSameOriginChallengeOnly() throws Exception {
        LiveNetwork network = capture(new Request.Builder().url(origin.replace("://", "://user:pw@") + "/digest").build());
        assertTrue(network.requiresScopedTransport());
        get(network, origin + "/digest");
        assertEquals("Basic dXNlcjpwdw==", seen.get(2).authorization());
        assertTrue(seen.get(3).authorization().startsWith("Digest "));
        get(network, origin + "/away");
        assertNull(seen.get(5).authorization());
        get(LiveNetwork.direct(), origin + "/segment");
        assertNull(seen.get(6).authorization());
    }

    @Test public void explicitDestinationRulesRunAfterPlaylistHeadersAreStripped() throws Exception {
        Header rule = new Header() {
            @Override public String getHost() { return "cdn.example"; }
            @Override public JsonObject getHeader() {
                JsonObject headers = new JsonObject();
                headers.addProperty("X-Source", "destination");
                return headers;
            }
        };
        LiveNetwork network = LiveNetwork.create(List.of(rule), List.of(), List.of());
        OkHttpClient client = OkHttp.forMedia(local(network), origin + "/master");
        for (String url : List.of(origin + "/away", other + "/segment")) {
            try (Response response = client.newCall(new Request.Builder().url(url)
                    .header("Cookie", "session=1").header("Authorization", "Bearer private").build()).execute()) {
                assertEquals(200, response.code());
            }
        }
        assertEquals(new Seen("/away", "Bearer private", "session=1", null), seen.get(0));
        assertEquals(new Seen("/child", null, null, "destination"), seen.get(1));
        assertEquals(new Seen("/segment", null, null, "destination"), seen.get(2));
    }
}
