package com.fongmi.android.tv.player.media;

import android.net.Uri;

import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.utils.SubtitleFile;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Runs on the playback resolver's worker, only for a directly opened local file. */
public final class LocalSubtitleScanner {

    private static final int MAX_ENTRIES = 4096;
    private static final int MAX_TRACKS = 16;
    private static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}(?:-[a-z]{4})?(?:-[a-z]{2})?");

    private LocalSubtitleScanner() {
    }

    public static List<Sub> scan(String url) {
        return findFiles(url).stream().map(track -> Sub.from(track.name(), Uri.fromFile(track.file()).toString(),
                track.language(), SubtitleFile.getMimeType(track.file().getName(), null))).toList();
    }

    record Sidecar(File file, String name, String language) {}

    static List<Sidecar> findFiles(String url) {
        if (url == null || url.startsWith("//")) return List.of();
        if (!url.startsWith("/") && !url.regionMatches(true, 0, "file:/", 0, 6)) return List.of();
        try {
            // File(URI) decodes escaped names and rejects authorities, queries and fragments.
            File video = url.startsWith("/") ? new File(url) : new File(URI.create(url));
            File parent = video.getParentFile();
            String title = basename(video.getName());
            if (parent == null || title.isEmpty() || !video.isFile()) return List.of();
            List<Sidecar> matches = new ArrayList<>();
            try (var entries = Files.newDirectoryStream(parent.toPath())) {
                int visited = 0;
                for (Path entry : entries) {
                    if (++visited > MAX_ENTRIES || Thread.currentThread().isInterrupted()) break;
                    String filename = entry.getFileName().toString();
                    if (!filename.regionMatches(true, 0, title, 0, title.length()) || !SubtitleFile.isSidecar(filename)) continue;
                    String name = basename(filename);
                    String language = language(title, name);
                    if (language == null || !Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(entry)) continue;
                    File file = entry.toFile();
                    if (!video.equals(file)) matches.add(new Sidecar(file, name, language));
                }
            }
            Comparator<Sidecar> order = Comparator.comparing((Sidecar track) -> !title.equalsIgnoreCase(track.name()))
                    .thenComparing(track -> track.file().getName(), String.CASE_INSENSITIVE_ORDER);
            return matches.stream().sorted(order).limit(MAX_TRACKS).toList();
        } catch (IOException | DirectoryIteratorException | IllegalArgumentException | SecurityException ignored) {
            // A provider may grant access to the selected video but not its siblings.
            return List.of();
        }
    }

    private static String basename(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    private static String language(String title, String name) {
        if (name.equalsIgnoreCase(title)) return "";
        if (name.length() <= title.length() || name.charAt(title.length()) != '.') return null;
        String suffix = name.substring(title.length() + 1).toLowerCase(Locale.ROOT).replace('_', '-');
        String tag = suffix.split("\\.", 2)[0];
        return switch (tag) {
            case "chs", "简中", "简体", "简体中文" -> "zh-Hans";
            case "cht", "繁中", "繁体", "繁體", "繁體中文" -> "zh-Hant";
            case "zho", "chi", "中文" -> "zh";
            case "eng", "english", "英文" -> "en";
            case "forced", "sdh" -> "";
            default -> LANGUAGE.matcher(tag).matches() ? Locale.forLanguageTag(tag).toLanguageTag() : null;
        };
    }
}
