import com.fongmi.android.tv.player.media.MediaCacheKey;

import java.util.LinkedHashMap;
import java.util.Map;

public final class MediaCacheKeyTest {
    private static final String SUB = "https://subscription.example/feed?token=sample";
    private static final String HLS = "https://media.example/list.m3u8?token=sample";
    private static final String SEGMENT = "https://media.example/part.ts?token=sample";

    public static void main(String[] args) {
        String scope = MediaCacheKey.scope(1, SUB, "repository", "source", "network");
        var headers = new LinkedHashMap<String, String>();
        headers.put("Cookie", "token=sample");
        headers.put("User-Agent", "sample");
        var read = MediaCacheKey.forItem(scope, HLS, headers);
        headers.clear();
        headers.put("User-Agent", "sample");
        headers.put("Cookie", "token=sample");
        var write = MediaCacheKey.forItem(scope, HLS, headers);
        check(read.equals(write) && read.hashCode() == write.hashCode(), "MediaItem tag equality");
        String key = read.resource(SEGMENT);
        check(key.matches("media2:[0-9a-f]{64}:[0-9a-f]{64}"), "no plaintext URI or credentials");
        check(key.equals(write.resource(SEGMENT)), "same resource, independent header order");
        check(!key.equals(write.resource(SEGMENT + "2")), "signed segment changed");
        check(!key.equals(MediaCacheKey.forItem(scope, HLS + "2", headers).resource(SEGMENT)), "manifest changed");
        for (String changed : new String[]{
                MediaCacheKey.scope(2, SUB, "repository", "source", "network"),
                MediaCacheKey.scope(1, SUB + "2", "repository", "source", "network"),
                MediaCacheKey.scope(1, SUB, "other", "source", "network"),
                MediaCacheKey.scope(1, SUB, "repository", "other", "network"),
                MediaCacheKey.scope(1, SUB, "repository", "source", "other")}) {
            check(!key.equals(MediaCacheKey.forItem(changed, HLS, headers).resource(SEGMENT)), "cross-source isolation");
        }
        check(!MediaCacheKey.scope(1, "a", "bc", "", "").equals(MediaCacheKey.scope(1, "ab", "c", "", "")), "field boundaries");
        headers.put("Cookie", "token=other");
        check(!key.equals(MediaCacheKey.forItem(scope, HLS, headers).resource(SEGMENT)), "different account");
        check(!MediaCacheKey.forItem(null, HLS, Map.of()).equals(MediaCacheKey.forItem(null, HLS, Map.of())), "unbound items");
        System.out.println("PASS: scoped Media3 cache keys, URL privacy and media item equality");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
