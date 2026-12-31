package com.fongmi.tv.core.feed;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class PluginManifestTest {
    private static final String ROOT = "https://user:password@feed.example/list?token=secret";
    private static final String BODY = """
        {"spider":"https://cdn.example/a.jar;md5;123456","pluginTrust":{"allow":true},"sites":[
          {"key":"cms","api":"https://cms.example/list.json","type":1},
          {"key":"demo","type":"3","name":"插件","api":"csp_Demo","ext":{"token":"never expose"}},
          {"key":"py","type":3,"api":"https://py.example/app.py?key=sensitive"},
          {"key":"js","type":3,"api":"./code.js"},
          {"key":"internal","type":3,"api":"csp_Internal"}]}
        """;

    private static JsonObject feed(String content) throws Exception {
        return ResourceFeed.refresh("1", ROOT, null, (url, etag, left) -> {
            assertEquals("validation must not download any plugin", ROOT, url);
            return new ResourceFeed.Response(url, "", content, content.length());
        });
    }

    private static PluginManifest inspect(JsonObject snapshot) {
        return PluginManifest.inspect(ROOT, snapshot, "csp_Internal"::equals);
    }

    @Test public void onlyExternalCodeRequiresTrustAndMetadataHidesCredentials() throws Exception {
        JsonObject snapshot = feed(BODY);
        PluginManifest manifest = inspect(snapshot);
        assertEquals(3, manifest.count());
        assertEquals(List.of("feed.example", "cdn.example", "py.example"), manifest.sources());
        assertEquals(List.of("JAR", "Python", "JavaScript"), manifest.kinds());
        assertEquals(64, manifest.digest().length());
        assertFalse(manifest.toString().contains("secret"));
        assertFalse(manifest.toString().contains("sensitive"));
        assertFalse(manifest.toString().contains("password"));
        assertFalse(manifest.toString().contains("never expose"));
        var sites = snapshot.getAsJsonArray("sites");
        var allowed = sites.asList().stream().map(e -> e.getAsJsonObject())
                .filter(e -> !PluginManifest.externalSite(e, "csp_Internal"::equals))
                .map(PluginManifest::passive).map(e -> e.get("key").getAsString()).toList();
        assertEquals(List.of("cms", "internal"), allowed);
        assertTrue(sites.get(0).getAsJsonObject().has("jar"));
        assertFalse(PluginManifest.passive(sites.get(0).getAsJsonObject()).has("jar"));
    }

    @Test public void permissionFollowsSourceAndDeclarationsNotDisplayFields() throws Exception {
        String digest = inspect(feed(BODY)).digest();
        assertEquals(digest, inspect(feed(BODY.replace("插件", "其他名字").replace("list.json", "list2.json"))).digest());
        for (String updated : List.of(BODY.replace("a.jar", "b.jar"), BODY.replace("123456", "789abc"),
                BODY.replace("never expose", "updated"), BODY.replace("code.js", "next.js"),
                BODY.replace("app.py", "new.py"), BODY.replace("csp_Demo", "csp_New")))
            assertNotEquals(digest, inspect(feed(updated)).digest());
        assertNotEquals(digest, PluginManifest.inspect(ROOT + "&scope=2", feed(BODY), "csp_Internal"::equals).digest());
    }

    @Test public void childOriginAndRedirectAreBoundEvenForAbsolutePlugins() throws Exception {
        String[] origin = {"https://a.example/child", "https://b.example/child", "https://a.example/child"};
        java.util.Set<String> digests = new java.util.HashSet<>();
        for (int i = 0; i < origin.length; i++) {
            String child = origin[i];
            String base = i == 2 ? "https://redirect.example/child" : child;
            JsonObject snapshot = ResourceFeed.refresh("1", ROOT, null, (url, etag, left) -> {
                String body = url.equals(ROOT) ? "{\"urls\":[\"" + child + "\"]}" :
                        "{\"sites\":[{\"key\":\"a\",\"api\":\"csp_Demo\",\"jar\":\"https://cdn.example/a.jar\"}]}";
                return new ResourceFeed.Response(url.equals(ROOT) ? ROOT : base, "", body, body.length());
            });
            digests.add(inspect(snapshot).digest());
        }
        assertEquals(3, digests.size());
    }

    @Test public void cmsOnlyAndUnusedSpiderDoNotPrompt() throws Exception {
        JsonObject cms = feed("""
            {"spider":"./unused.jar","sites":[{"key":"cms","api":"https://cms.example/list.json"}],
             "parses":[{"name":"safe","type":1,"url":"https://json.example/"}]}
            """);
        assertNull(inspect(cms));
        assertFalse(PluginManifest.externalParser(cms.getAsJsonArray("parses").get(0).getAsJsonObject()));
    }

    @Test public void blocksJarParsersAndInlineScriptsWithoutMutatingTheSnapshot() throws Exception {
        JsonObject cms = feed("""
            {"spider":"./main.jar","sites":[{"key":"cms","api":"https://cms.example/","click":"run()"}],
             "parses":[{"name":"a","type":2},{"name":"b","type":"3"},{"type":0,"url":"javascript:run()"}],
             "rules":[{"hosts":["example"],"script":["run()"]}]}
            """);
        PluginManifest manifest = inspect(cms);
        assertTrue(manifest.kinds().containsAll(List.of("JAR", "JavaScript")));
        for (var parser : cms.getAsJsonArray("parses")) assertTrue(PluginManifest.externalParser(parser.getAsJsonObject()));
        var rule = cms.getAsJsonArray("rules").get(0).getAsJsonObject();
        assertFalse(PluginManifest.passive(rule).has("script"));
        assertTrue(PluginManifest.passive(rule).has("hosts"));
        assertTrue(rule.has("script"));
        assertFalse(PluginManifest.passive(cms.getAsJsonArray("sites").get(0).getAsJsonObject()).has("click"));
        var changed = JsonParser.parseString(cms.toString().replace("run()", "changed()")).getAsJsonObject();
        assertNotEquals(manifest.digest(), inspect(changed).digest());
    }
}
