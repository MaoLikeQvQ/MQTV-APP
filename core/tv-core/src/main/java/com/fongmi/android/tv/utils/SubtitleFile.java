package com.fongmi.android.tv.utils;

import androidx.media3.common.MimeTypes;

import java.util.Locale;

/** Shared by file selection, archive extraction and both players. */
public final class SubtitleFile {

    private SubtitleFile() {
    }

    static String extension(String text) {
        if (text == null || text.isEmpty()) return "";
        String path = text.trim();
        if (path.contains("://")) {
            int query = path.indexOf('?');
            if (query >= 0) path = path.substring(0, query);
            int fragment = path.indexOf('#');
            if (fragment >= 0) path = path.substring(0, fragment);
        }
        int dot = path.lastIndexOf('.');
        return dot > path.lastIndexOf('/') ? path.substring(dot).toLowerCase(Locale.ROOT) : "";
    }

    private static String mimeType(String extension) {
        return switch (extension) {
            case ".srt" -> MimeTypes.APPLICATION_SUBRIP;
            case ".vtt", ".webvtt" -> MimeTypes.TEXT_VTT;
            case ".ass", ".ssa" -> MimeTypes.TEXT_SSA;
            case ".ttml", ".xml", ".dfxp" -> MimeTypes.APPLICATION_TTML;
            default -> null;
        };
    }

    public static boolean isSubtitle(String text) {
        return mimeType(extension(text)) != null;
    }

    public static boolean isSidecar(String text) {
        String extension = extension(text);
        // Plain XML can also be danmaku or configuration. It requires explicit selection.
        return !".xml".equals(extension) && mimeType(extension) != null;
    }

    public static String getMimeType(String name, String path) {
        String type = mimeType(extension(name));
        if (type == null) type = mimeType(extension(path));
        if (type != null) return type;
        return (name == null || name.isEmpty()) && (path == null || path.isEmpty()) ? "" : MimeTypes.APPLICATION_SUBRIP;
    }

    public static String getMimeType(String format, String name, String path) {
        if (format == null || format.isBlank()) return getMimeType(name, path);
        String type = format.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        String fromExtension = mimeType(type.startsWith(".") ? type : "." + type);
        if (fromExtension != null) return fromExtension;
        return switch (type) {
            case MimeTypes.TEXT_VTT, "application/vtt" -> MimeTypes.TEXT_VTT;
            case MimeTypes.TEXT_SSA, "text/x-ass", "text/ass", "text/ssa" -> MimeTypes.TEXT_SSA;
            case MimeTypes.APPLICATION_TTML -> MimeTypes.APPLICATION_TTML;
            case MimeTypes.APPLICATION_SUBRIP, "text/srt", "application/srt" -> MimeTypes.APPLICATION_SUBRIP;
            case "text/plain", "application/octet-stream" -> getMimeType(name, path);
            default -> format;
        };
    }
}
