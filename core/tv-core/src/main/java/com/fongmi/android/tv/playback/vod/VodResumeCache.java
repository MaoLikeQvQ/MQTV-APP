package com.fongmi.android.tv.playback.vod;

import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.player.media.MediaCacheKey;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** A short, bounded cache of successful public resolver links. No request IDs or headers on disk. */
final class VodResumeCache {
    private static final long LIFETIME = TimeUnit.MINUTES.toMillis(30);
    private static final int MAX_ENTRIES = 48;
    private final File file;

    VodResumeCache(File root, String scope, String flag, String episode) {
        String key = MediaCacheKey.scope(1, scope, flag, episode, "vod-resume");
        file = new File(new File(root, "vod-resume"), key + ".url");
    }

    static boolean publicUrl(String url, boolean media) {
        if (url == null || url.length() > 2048 || SourcePolicy.netdiskShare(url)) return false;
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) return false;
            // Reject IP literals, local proxies, signed links, credentials and custom ports.
            if (uri.getRawUserInfo() != null || uri.getPort() != -1 || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getHost() == null) return false;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (!host.matches("[a-z0-9.-]+\\.[a-z]{2,}") || host.endsWith(".local")
                    || host.endsWith(".localhost") || host.endsWith(".internal") || host.endsWith(".lan")) return false;
            String path = uri.getRawPath().toLowerCase(Locale.ROOT);
            if (!path.matches("[a-z0-9._/-]*") || path.matches(".*(?:auth|signature|token|proxy|cookie|secret).*")) return false;
            return !media || path.endsWith(".m3u8") || path.endsWith(".mp4");
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    String read(long now) {
        if (!file.isFile()) return null;
        long age = now - file.lastModified();
        if (age >= 0 && age < LIFETIME && file.length() <= 2048) {
            try {
                String url = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                if (publicUrl(url, true)) return url;
            } catch (IOException ignored) {}
        }
        remove();
        return null;
    }

    void remove() {
        file.delete();
    }

    void write(String url) {
        if (!publicUrl(url, true)) return;
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) return;
        File temp = new File(folder, file.getName() + ".tmp");
        try {
            Files.write(temp.toPath(), url.getBytes(StandardCharsets.UTF_8));
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            File[] files = folder.listFiles((dir, name) -> name.endsWith(".url"));
            if (files == null || files.length <= MAX_ENTRIES) return;
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (int i = 0; i < files.length - MAX_ENTRIES; i++) files[i].delete();
        } catch (IOException ignored) {
            temp.delete();
        }
    }
}
