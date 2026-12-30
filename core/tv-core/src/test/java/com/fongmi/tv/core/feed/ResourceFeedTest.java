package com.fongmi.tv.core.feed;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class ResourceFeedTest {
    private static final String ROOT = "https://media.example/tv/config.json?k=1&k=2&client=mobile&v=%2B%20";
    private static final String A = "https://media.example/tv/first/a.json";
    private static final String B = "https://media.example/tv/second/b.json";
    private static final String DIRECTORY = """
            {"version":"dir","urls":[{"url":"./first/a.json"},{"url":"second/b.json"},"./first/a.json"]}
            """;
    private static final String CONTENT = """
            {"spider":"../main.jar;md5;ab12","parses":[{"name":"parser","url":"./parse?url="}],
             "hosts":["example=127.0.0.1"],"headers":[{"host":"example","header":{"X-Repo":"ONE"}}],
             "proxy":[{"name":"ONE"}],"sites":[{"key":"demo","api":"csp_Demo","name":"线路一","type":3,
             "ext":"./rules.json","quickSearch":0,"custom":{"value":"./not-a-path"}}]}
            """;

    private final Map<String, String> sources = new HashMap<>();
    private final List<String> requests = new ArrayList<>();

    private ResourceFeed.Response fetch(String url, String etag, int remaining) {
        requests.add(url);
        assertTrue("unexpected network or plugin access", sources.containsKey(url));
        String body = sources.get(url);
        if (body == null) {
            assertEquals("etag:" + url, etag);
            return new ResourceFeed.Response(url, etag, null, 0);
        }
        return new ResourceFeed.Response(url, "etag:" + url, body, body.getBytes(StandardCharsets.UTF_8).length);
    }

    private JsonObject refresh(JsonObject previous) throws Exception {
        return ResourceFeed.refresh(previous == null ? ROOT : "42", ROOT, previous, this::fetch);
    }

    private static JsonObject site(JsonObject snapshot, int index) {
        return snapshot.getAsJsonArray("sites").get(index).getAsJsonObject();
    }

    @Test public void singleWarehousePreservesFieldsAndAddress() throws Exception {
        sources.put(ROOT, CONTENT);
        JsonObject snapshot = refresh(null);
        assertEquals(List.of(ROOT), requests);
        assertEquals(1, snapshot.get("count").getAsInt());
        assertFalse(snapshot.has("data"));
        JsonObject item = site(snapshot, 0);
        assertEquals("demo", item.get("key").getAsString());
        assertEquals("csp_Demo", item.get("api").getAsString());
        assertEquals("https://media.example/main.jar;md5;ab12", item.get("jar").getAsString());
        assertEquals("https://media.example/tv/rules.json", item.get("ext").getAsString());
        assertEquals("./not-a-path", item.getAsJsonObject("custom").get("value").getAsString());
        assertEquals(0, item.get("quickSearch").getAsInt());
        assertEquals(1, item.get("changeable").getAsInt());
        sources.put(ROOT, CONTENT.replace("\"key\":\"demo\",\"api\":\"csp_Demo\"", "\"api\":\"csp_Demo\",\"key\":\"demo\""));
        assertEquals(snapshot.get("version"), refresh(null).get("version"));
    }

    @Test public void tvadminPreservesVersionScriptParametersAndStructuredExtensions() throws Exception {
        sources.put(ROOT, """
                {"version":"V3","count":999,"sites":[
                 {"key":"a","api":"./js/index.js?file=../hello&arg=./a","ext":{"path":"./raw"},"jar":"./custom.jar"},
                 {"key":"b","api":"./main.py","ext":["../raw"],"searchable":0,"changeable":0},
                 {"key":"b","api":"./dup.py"}],"spider":"./ignored.jar","flags":["vip"],"ads":["ads.example"]}
                """);
        JsonObject snapshot = refresh(null);
        assertEquals("V3", snapshot.get("version").getAsString());
        assertEquals(2, snapshot.get("count").getAsInt());
        assertEquals("https://media.example/tv/js/index.js?file=../hello&arg=./a", site(snapshot, 0).get("api").getAsString());
        assertEquals("https://media.example/tv/custom.jar", site(snapshot, 0).get("jar").getAsString());
        assertEquals("./raw", site(snapshot, 0).getAsJsonObject("ext").get("path").getAsString());
        assertEquals("../raw", site(snapshot, 1).getAsJsonArray("ext").get(0).getAsString());
        assertEquals(0, site(snapshot, 1).get("changeable").getAsInt());
    }

    @Test public void nestedMixedSourcesAreDistinctAndStableAcrossRestartAndReordering() throws Exception {
        sources.put(ROOT, DIRECTORY);
        sources.put(A, CONTENT.replace("{\"spider\"", "{\"urls\":[\"../second/b.json\"],\"spider\""));
        sources.put(B, CONTENT.replace("ONE", "TWO").replace("main.jar", "second.jar"));
        JsonObject first = refresh(null);
        assertEquals(List.of(ROOT, A, B), requests);
        assertEquals(2, first.get("count").getAsInt());
        JsonObject a = site(first, 0);
        JsonObject b = site(first, 1);
        assertNotEquals(a.get("key"), b.get("key"));
        assertEquals("demo", b.get("originalKey").getAsString());
        assertNotEquals(a.get("jar"), b.get("jar"));
        assertEquals("https://media.example/tv/second/rules.json", b.get("ext").getAsString());
        JsonObject rules = ResourceFeed.globals(first, ResourceFeed.owner(b));
        assertEquals("TWO", rules.getAsJsonArray("proxy").get(0).getAsJsonObject().get("name").getAsString());
        assertTrue(rules.get("headers").toString().contains("TWO"));
        assertEquals("https://media.example/tv/second/parse?url=",
                rules.getAsJsonArray("parses").get(0).getAsJsonObject().get("url").getAsString());
        sources.put(ROOT, "{\"urls\":[\"second/b.json\",\"first/a.json\"]}");
        sources.put(A, null);
        sources.put(B, null);
        JsonObject next = refresh(JsonParser.parseString(first.toString()).getAsJsonObject());
        assertEquals(b.get("key"), site(next, 0).get("key"));
        assertEquals(a.get("key"), site(next, 1).get("key"));
    }

    @Test public void redirectedChildKeepsLegacyAddressAcross304() throws Exception {
        sources.put(ROOT, DIRECTORY);
        sources.put(A, CONTENT);
        sources.put(B, CONTENT);
        JsonObject result = ResourceFeed.refresh(ROOT, ROOT, null, (url, etag, remaining) -> {
            var body = fetch(url, etag, remaining);
            return !url.equals(A) ? body : new ResourceFeed.Response(
                    "https://redirect.example/final.json", body.etag(), body.body(), body.bytes());
        });
        sources.replaceAll((url, ignored) -> null);
        JsonObject cached = refresh(result);
        assertEquals(A, ResourceFeed.sourceAddress(cached, ResourceFeed.owner(site(cached, 0))));
        assertEquals(B, ResourceFeed.sourceAddress(cached, ResourceFeed.owner(site(cached, 1))));
    }

    @Test public void parent304StillRevalidatesChildrenAndFailuresLeaveSnapshotUntouched() throws Exception {
        sources.put(ROOT, DIRECTORY);
        sources.put(A, CONTENT);
        sources.put(B, CONTENT);
        JsonObject first = refresh(null);
        sources.replaceAll((key, value) -> null);
        requests.clear();
        JsonObject same = refresh(first);
        assertEquals(List.of(ROOT, A, B), requests);
        assertEquals(first, same);
        sources.put(B, CONTENT.replace("线路一", "线路二"));
        JsonObject second = refresh(first);
        assertNotEquals(first.get("version"), second.get("version"));
        assertEquals("线路二", site(second, 1).get("name").getAsString());
        assertEquals(site(first, 1).get("key"), site(second, 1).get("key"));
        String committed = second.toString();
        sources.put(A, CONTENT.replace("线路一", "改动"));
        sources.put(B, "<html>error</html>");
        assertThrows(IllegalArgumentException.class, () -> refresh(second));
        assertEquals(committed, second.toString());
    }

    @Test public void explicitEmptyAndUncached304() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        JsonObject snapshot = ResourceFeed.refresh("id", ROOT, null, (url, etag, remaining) -> {
            assertEquals("", etag);
            if (calls.incrementAndGet() == 1) return new ResourceFeed.Response(url, "", null, 0);
            return new ResourceFeed.Response(url, "", "{\"sites\":[],\"count\":0}", 22);
        });
        assertEquals(2, calls.get());
        assertEquals(0, snapshot.get("count").getAsInt());
        for (String invalid : List.of("{}", "[]", "{\"sites\":[]}", "{\"sites\":[{}]}", "{\"urls\":[{}]}")) {
            sources.put(ROOT, invalid);
            assertThrows(IllegalArgumentException.class, () -> refresh(null));
        }
    }

    @Test public void onlyRemoteRulesAreFetchedAndExpandedBeforeActivation() throws Exception {
        sources.put(ROOT, CONTENT.replace("{\"spider\"", "{\"rules\":[\"./rules/list.json\"],\"spider\""));
        String rule = "https://media.example/tv/rules/list.json";
        sources.put(rule, "[{\"name\":\"r\"}]");
        JsonObject snapshot = refresh(null);
        assertEquals(List.of(ROOT, rule), requests);
        assertTrue(snapshot.getAsJsonArray("rules").get(0).isJsonObject());
        sources.put(ROOT, null);
        assertEquals(snapshot, refresh(snapshot));
    }

    @Test public void tvadminProxyDomainsDoNotCreateRequestsOrHideInlineRules() throws Exception {
        sources.put(ROOT, """
                {"version":"v1","count":1,"sites":[{"key":"a","api":"csp_Main"}],
                 "proxy":["cdn.example.org","*.example.com",{"name":"local","hosts":["media.example"]},"other.example"]}
                """);
        JsonObject snapshot = refresh(null);
        assertEquals(List.of(ROOT), requests);
        assertEquals("v1", snapshot.get("version").getAsString());
        assertEquals("a", site(snapshot, 0).get("key").getAsString());
        assertEquals(1, snapshot.getAsJsonArray("proxy").size());
        assertEquals("local", snapshot.getAsJsonArray("proxy").get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test public void tvboxChildKeepsWorkingRulesAndRetriesFailedFilesOn304() throws Exception {
        String file = "https://media.example/tv/first/proxy.json?v=2";
        String remote = "https://rules.example/list";
        sources.put(ROOT, "{\"urls\":[\"first/a.json\"]}");
        sources.put(A, """
                {"sites":[{"key":"child","api":"csp_Child"}],
                 "proxy":["cdn.example","proxy.json?v=2",{"name":"inline"},"https://rules.example/list"],
                 "rules":["./missing.json","./invalid.json",{"name":"ok"}]}
                """);
        sources.put(remote, "[{\"name\":\"remote\"}]");
        sources.put("https://media.example/tv/first/invalid.json", "<html>error</html>");
        ResourceFeed.Fetcher fetcher = (url, etag, remaining) -> {
            if (url.endsWith("/missing.json")) throw new IllegalArgumentException("订阅请求失败 HTTP 404");
            if (url.equals(file) && !sources.containsKey(file)) throw new java.net.SocketTimeoutException();
            return fetch(url, etag, remaining);
        };
        JsonObject snapshot = ResourceFeed.refresh(ROOT, ROOT, null, fetcher);
        String owner = ResourceFeed.owner(site(snapshot, 0));
        JsonObject globals = ResourceFeed.globals(snapshot, owner);
        assertEquals(1, globals.getAsJsonArray("rules").size());
        assertEquals(JsonParser.parseString("[{\"name\":\"inline\"},{\"name\":\"remote\"}]"), globals.get("proxy"));
        sources.put(ROOT, null);
        sources.put(A, null);
        sources.put(file, "[{\"name\":\"recovered\"}]");
        JsonObject refreshed = ResourceFeed.refresh(ROOT, ROOT, snapshot, fetcher);
        assertEquals("recovered", ResourceFeed.globals(refreshed, owner).getAsJsonArray("proxy")
                .get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test public void optionalFilesCannotBypassCancellationOrLimits() {
        sources.put(ROOT, "{\"sites\":[{\"key\":\"a\",\"api\":\"csp_Foo\"}],\"rules\":\"rules.json\"}");
        assertThrows(InterruptedException.class, () -> ResourceFeed.refresh(ROOT, ROOT, null, (url, etag, remaining) -> {
            if (url.equals(ROOT)) return fetch(url, etag, remaining);
            throw new InterruptedException();
        }));
        assertThrows(IllegalArgumentException.class, () -> ResourceFeed.refresh(ROOT, ROOT, null,
                (url, etag, remaining) -> url.equals(ROOT) ? fetch(url, etag, remaining)
                        : new ResourceFeed.Response(url, "", "[]", remaining + 1)));
    }

    @Test public void mixedDirectoryKeepsParentAndDoesNotTrustWireOwnership() throws Exception {
        sources.put(ROOT, """
                {"sites":[{"key":"demo","api":"csp_Top","_repository":"forged"}],"spider":"./parent.jar",
                "urls":["?part=1&part=2"],"_repositories":{"forged":{}}}
                """);
        sources.put("https://media.example/tv/config.json?part=1&part=2", """
                {"sites":[{"key":"demo","api":"csp_Child"}]}
                """);
        JsonObject snapshot = refresh(null);
        assertEquals(2, snapshot.get("count").getAsInt());
        assertEquals("", ResourceFeed.owner(site(snapshot, 0)));
        assertEquals("demo", site(snapshot, 0).get("key").getAsString());
        assertFalse(site(snapshot, 1).has("jar"));
        assertNotEquals(site(snapshot, 0).get("key"), site(snapshot, 1).get("key"));
        assertFalse(snapshot.getAsJsonObject("_repositories").has("forged"));
        sources.replaceAll((url, value) -> null);
        assertEquals(snapshot, refresh(snapshot));
    }

    @Test public void serviceErrorCannotClearAValidSnapshot() throws Exception {
        sources.put(ROOT, CONTENT);
        JsonObject first = refresh(null);
        sources.put(ROOT, """
                {"msg":"invalid token","count":0,"sites":[]}
                """);
        assertThrows(IllegalArgumentException.class, () -> refresh(first));
        assertEquals(1, first.get("count").getAsInt());
    }

    @Test public void recursionAndDownloadLimitsRejectIncompleteCandidates() {
        sources.put(ROOT, "{\"urls\":[\"first/a.json\"]}");
        sources.put(A, "{\"urls\":[\"" + ROOT + "\"]}");
        assertThrows(IllegalArgumentException.class, () -> refresh(null));
        assertEquals(List.of(ROOT, A), requests);
        assertThrows(IllegalArgumentException.class, () -> ResourceFeed.refresh("1", ROOT, null,
                (url, etag, remaining) -> new ResourceFeed.Response(url, "", CONTENT, remaining + 1)));
        AtomicInteger depth = new AtomicInteger();
        assertThrows(IllegalArgumentException.class, () -> ResourceFeed.refresh("1", ROOT, null,
                (url, etag, remaining) -> new ResourceFeed.Response(url, "",
                        "{\"urls\":[\"" + depth.incrementAndGet() + ".json\"]}", 20)));
        assertTrue(depth.get() < 20);
    }
}
