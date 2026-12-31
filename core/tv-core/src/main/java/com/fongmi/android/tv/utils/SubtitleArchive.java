package com.fongmi.android.tv.utils;

import com.github.catvod.utils.Crypto;
import com.github.catvod.utils.Path;

import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

public final class SubtitleArchive {

    private static final String ZIP = ".zip";
    private static final String CACHE_DIR = "subtitle/";
    private static final int MAX_ENTRIES = 256;
    private static final long MAX_DOWNLOAD_BYTES = 32L * 1024 * 1024;
    private static final long MAX_EXTRACTED_BYTES = 128L * 1024 * 1024;

    public static boolean isZip(String name, String url) {
        return ZIP.equals(SubtitleFile.extension(name)) || ZIP.equals(SubtitleFile.extension(url));
    }

    public static boolean isSupported(String name, String url) {
        return SubtitleFile.isSubtitle(name) || SubtitleFile.isSubtitle(url) || isZip(name, url);
    }

    public static File getDir(String url) {
        return Path.cache(CACHE_DIR + getKey(url));
    }

    public static Download createDownload(String name, String url) {
        return Download.create(url, getFile(name, url)).maxBytes(MAX_DOWNLOAD_BYTES);
    }

    public static List<File> unzip(File archive, File dir) {
        Path.clear(dir);
        if (!FileUtil.zipDecompress(archive, dir, MAX_ENTRIES, MAX_EXTRACTED_BYTES)) Path.clear(dir);
        return findSubtitles(dir);
    }

    private static List<File> findSubtitles(File dir) {
        try (var paths = Files.walk(dir.toPath())) {
            return paths.map(java.nio.file.Path::toFile).filter(File::isFile).filter(file -> SubtitleFile.isSubtitle(file.getName())).toList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static String getKey(String url) {
        return Crypto.md5(url);
    }

    private static File getFile(String name, String url) {
        boolean archive = isZip(name, url);
        String extension = archive ? ZIP : getSubtitleExtension(name, url);
        return Path.cache(CACHE_DIR + getKey(url) + extension);
    }

    private static String getSubtitleExtension(String name, String url) {
        if (SubtitleFile.isSubtitle(name)) return SubtitleFile.extension(name);
        if (SubtitleFile.isSubtitle(url)) return SubtitleFile.extension(url);
        return "";
    }
}
