package com.fongmi.android.tv.playback.vod;

import java.io.File;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class VodResumeCacheTest {
    private static void check(boolean valid, String cause) {
        if (!valid) throw new AssertionError(cause);
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("mqtv-resume").toFile();
        try {
            String media = "https://cdn.example.org/movie/05.m3u8";
            VodResumeCache first = new VodResumeCache(root, "sub1", "line", "5");
            first.write(media);
            long now = System.currentTimeMillis();
            long later = now + TimeUnit.MINUTES.toMillis(10);
            VodResumeCache reopened = new VodResumeCache(root, "sub1", "line", "5");
            check(media.equals(reopened.read(later)), "10-minute reopen");
            check(new VodResumeCache(root, "sub2", "line", "5").read(later) == null, "subscription isolation");
            check(new VodResumeCache(root, "sub1", "other", "5").read(later) == null, "line isolation");
            check(new VodResumeCache(root, "sub1", "line", "6").read(later) == null, "episode isolation");
            check(reopened.read(now + TimeUnit.MINUTES.toMillis(31)) == null, "expired result");
            first.write(media);
            reopened.remove();
            check(first.read(now + 1000) == null, "failed URL must not survive");
            first.write(media);
            check(reopened.read(now - 10000) == null, "clock rollback");
            for (String invalid : List.of("https://u:p@cdn.example.org/5.mp4", "https://cdn.example.org/5.mp4?sig=a",
                    "https://pan.quark.cn/movie.mp4", "https://cdn.example.org/proxy/5.mp4", "https://cdn.example.org/a.html",
                    "http://localhost/a.mp4", "http://127.0.0.1/video.m3u8", "http://192.168.0.2/a.mp4", "http://[::1]/a.mp4",
                    "http://host.local/a.mp4", "file:///a.mp4", "magnet:abc")) {
                first.write(invalid);
                check(first.read(now + 1000) == null, "unsafe link");
            }
            first.write(media);
            File folder = new File(root, "vod-resume");
            Files.writeString(folder.listFiles()[0].toPath(), "corrupt");
            check(first.read(now + 1000) == null, "broken entry");
            for (int i = 0; i < 60; i++) new VodResumeCache(root, "scope", "line", "" + i).write(media);
            check(folder.list().length == 48, "bounded retention");
            check("05".equals(match("第5集", "04", "05", "06")), "equivalent numeric episode");
            check("第5集".equals(match("第5集", "第5集", "05")), "exact name wins");
            check(match("第5集", "第5集", "第5集") == null, "duplicate episode");
            check(match("第5集", "05", "5") == null, "ambiguous equivalent labels");
            check(match("第5集", "第1集") == null, "wrong single episode");
            check(match("第5集", "第5集预告", "第15集") == null, "partial episode name");
            System.out.println("PASS: VOD resume persistence, expiry, invalidation, privacy, bounded retention and episode continuity");
        } finally {
            try (var files = Files.walk(root.toPath())) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }

    private static String match(String expected, String... episodes) {
        return ResumeEpisode.find(List.of(episodes), value -> value, expected);
    }
}
