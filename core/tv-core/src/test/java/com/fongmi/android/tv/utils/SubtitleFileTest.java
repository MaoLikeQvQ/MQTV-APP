package com.fongmi.android.tv.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SubtitleFileTest {

    @Test public void displayNameAndSignedPathCanProvideTheFormat() {
        assertEquals("text/x-ssa", SubtitleFile.getMimeType("电影.Ass", "https://media.example/get?id=2"));
        assertEquals("text/vtt", SubtitleFile.getMimeType("English", "https://media.example/clip.VTT?sig=.ass#p"));
        assertEquals("application/ttml+xml", SubtitleFile.getMimeType("caption.dfxp", "https://media.example/clip.srt"));
        assertEquals("application/x-subrip", SubtitleFile.getMimeType("中文", "https://media.example/get"));
        assertEquals("", SubtitleFile.getMimeType(null, null));
    }

    @Test public void explicitFormatsTakePriorityAndUnknownMimeTypesArePreserved() {
        assertEquals("text/x-ssa", SubtitleFile.getMimeType("ASS", "test.vtt", null));
        assertEquals("text/vtt", SubtitleFile.getMimeType("text/vtt; charset=UTF-8", null, "caption.srt"));
        assertEquals("text/x-ssa", SubtitleFile.getMimeType("application/octet-stream", "test.SSA", null));
        assertEquals("application/pgs", SubtitleFile.getMimeType("application/pgs", "test.srt", null));
    }

    @Test public void automaticDetectionExcludesAmbiguousXmlAndArchives() {
        assertTrue(SubtitleFile.isSidecar("movie.WEBVTT"));
        assertTrue(SubtitleFile.isSidecar("https://media.example/clip.VTT?arg=1"));
        assertFalse(SubtitleFile.isSidecar("movie.xml"));
        assertFalse(SubtitleFile.isSidecar("movie.zip"));
        assertTrue(SubtitleArchive.isSupported("movie.xml", ""));
        assertTrue(SubtitleArchive.isSupported("movie.webvtt", ""));
        assertTrue(SubtitleArchive.isZip(null, "https://media.example/movie.ZIP#page"));
        assertFalse(SubtitleArchive.isSupported(null, "https://media.example/get?file=movie.vtt"));
    }
}
