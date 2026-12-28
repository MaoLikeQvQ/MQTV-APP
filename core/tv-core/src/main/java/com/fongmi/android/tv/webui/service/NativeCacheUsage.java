package com.fongmi.android.tv.webui.service;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;

/** A point-in-time estimate of app cache files. Never follow links outside the cache. */
record NativeCacheUsage(long cacheBytes, long playbackCacheBytes, boolean complete) {
    static NativeCacheUsage read(Path root) {
        class Counter extends SimpleFileVisitor<Path> {
            long bytes;
            long playback;
            boolean complete = true;

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (attributes.isRegularFile()) {
                    bytes += attributes.size();
                    Path relative = root.relativize(file);
                    if (relative.startsWith("exo") || relative.startsWith("mpv")) playback += attributes.size();
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException error) {
                complete = false;
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException error) {
                if (error != null) complete = false;
                return FileVisitResult.CONTINUE;
            }
        }
        Counter counter = new Counter();
        try {
            Files.walkFileTree(root, counter);
        } catch (IOException | SecurityException inaccessible) {
            counter.complete = false;
        }
        return new NativeCacheUsage(counter.bytes, counter.playback, counter.complete);
    }
}
