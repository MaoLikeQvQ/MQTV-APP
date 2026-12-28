package com.github.catvod.net;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static org.junit.Assert.*;

public class RepositoryHeadersTest {
    private static final String ORIGIN = "https://media.example/title/index.m3u8";
    private static final String CHILD = "https://cdn.example/chunk.ts";

    @Test public void literalHostRulesDoNotGrantCredentialsToLookalikeDomains() {
        assertTrue(RepositoryHeaders.matchesHost("cdn.example.com", "example.com"));
        assertTrue(RepositoryHeaders.matchesHost("cdn.example.com", "*.example.com"));
        assertTrue(RepositoryHeaders.matchesHost("example.com", "EXAMPLE.COM"));
        assertFalse(RepositoryHeaders.matchesHost("example.com.evil.invalid", "example.com"));
        assertFalse(RepositoryHeaders.matchesHost("badexample.com", "example.com"));
        assertFalse(RepositoryHeaders.matchesHost("example.com", ""));
        assertFalse(RepositoryHeaders.matchesHost("example.com", "["));
    }

    @Test public void onlyPortableHeadersMayReachAnUnscopedEngine() {
        assertTrue(RepositoryHeaders.portable(Map.of("User-Agent", "sample", "Referer", "https://media.example/")));
        for (String key : List.of("Authorization", "Cookie", "Proxy-Authorization", "X-Api-Key", "X-Token"))
            assertFalse(RepositoryHeaders.portable(Map.of(key, "private")));
        assertFalse(RepositoryHeaders.portable(Map.of("User-Agent", "sample\r\nX-Key: private")));
        assertFalse(RepositoryHeaders.portable(Map.of("Referer", "https://media.example/?token=private")));
        assertFalse(RepositoryHeaders.portable(Map.of("Origin", "https://user:pw@media.example")));
    }

    @Test public void directChildRequestsDoNotInheritCredentialsFromTheManifest() throws Exception {
        List<Request> seen = new ArrayList<>();
        OkHttpClient client = OkHttp.forMedia(capture(seen, false), ORIGIN);
        for (String url : List.of(ORIGIN, "https://media.example/segment.ts", CHILD,
                "http://media.example/downgrade.ts", "https://media.example:8443/different-port.ts"))
            try (Response response = client.newCall(request(url)).execute()) { assertEquals(200, response.code()); }
        assertEquals(5, seen.size());
        assertEquals("private", seen.get(0).header("Cookie"));
        assertEquals("private", seen.get(1).header("X-Api-Key"));
        for (Request request : seen.subList(2, seen.size())) assertFiltered(request);
    }

    @Test public void redirectedRequestsStripSecretsBeforeApplyingDestinationRules() throws Exception {
        List<Request> seen = new ArrayList<>();
        try (Response response = capture(seen, true).newCall(request(ORIGIN)).execute()) {
            assertEquals(200, response.code());
        }
        assertEquals(2, seen.size());
        assertEquals("private", seen.get(0).header("Cookie"));
        assertNull(seen.get(0).header("Proxy-Authorization"));
        assertFiltered(seen.get(1));
    }

    private static Request request(String url) {
        return new Request.Builder().url(url).header("Authorization", "private").header("Cookie", "private")
                .header("X-Api-Key", "private").header("Proxy-Authorization", "private")
                .header("User-Agent", "sample").header("Range", "bytes=10-20").build();
    }

    private static void assertFiltered(Request request) {
        assertNull(request.header("Authorization"));
        assertNull(request.header("Cookie"));
        assertNull(request.header("X-Api-Key"));
        assertNull(request.header("Proxy-Authorization"));
        assertEquals("sample", request.header("User-Agent"));
        assertEquals("bytes=10-20", request.header("Range"));
    }

    private static OkHttpClient capture(List<Request> seen, boolean redirect) {
        OkProxySelector selector = new OkProxySelector(false);
        return new OkHttpClient.Builder().followRedirects(false).proxySelector(selector)
                .addInterceptor(new ProxyRedirectInterceptor(selector, true))
                .addInterceptor(chain -> {
                    seen.add(chain.request());
                    Response.Builder builder = new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                            .message("mock").body(ResponseBody.EMPTY);
                    if (redirect && seen.size() == 1) return builder.code(302).header("Location", CHILD).build();
                    return builder.code(200).build();
                }).build();
    }
}
