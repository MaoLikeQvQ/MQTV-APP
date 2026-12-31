package com.fongmi.android.tv.player.media;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LocalSubtitleScannerTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void escapedFileUriFindsOnlyMatchingTracksWithLanguageTags() throws IOException {
        File video = folder.newFile("夜航 #1+.mkv");
        File exact = folder.newFile("夜航 #1+.srt");
        File chinese = folder.newFile("夜航 #1+.CHS.ass");
        File english = folder.newFile("夜航 #1+.en.forced.VTT");
        File traditional = folder.newFile("夜航 #1+.zh_Hant.ssa");
        folder.newFile("夜航 #1+.xml");
        folder.newFile("夜航 #1+.02.srt");
        folder.newFile("夜航 #1+2.ass");
        folder.newFolder("夜航 #1+.de.ass");
        var tracks = LocalSubtitleScanner.findFiles(video.toURI().toASCIIString());
        assertEquals(List.of(exact, chinese, english, traditional),
                tracks.stream().map(LocalSubtitleScanner.Sidecar::file).toList());
        assertEquals(List.of("", "zh-Hans", "en", "zh-Hant"),
                tracks.stream().map(LocalSubtitleScanner.Sidecar::language).toList());
        assertEquals(tracks, LocalSubtitleScanner.findFiles(video.getAbsolutePath()));
    }

    @Test public void noDirectoryFallbackOrScanningOfNonLocalUris() throws IOException {
        File video = folder.newFile("video.mp4");
        folder.newFile("other.srt");
        assertTrue(LocalSubtitleScanner.findFiles(video.getAbsolutePath()).isEmpty());
        folder.newFile("video.vtt");
        for (String prefix : List.of("https://media.example", "file://remote", "content://provider", ""))
            assertTrue(LocalSubtitleScanner.findFiles(prefix + (prefix.isEmpty() ? "video.mp4" : video.getAbsolutePath())).isEmpty());
        assertTrue(LocalSubtitleScanner.findFiles(video.toURI() + "?token=1").isEmpty());
    }

    @Test public void boundedTrackCountPreservesTheExactMatch() throws IOException {
        File video = folder.newFile("episode.mp4");
        for (int i = 0; i < 25; i++) folder.newFile("episode.en." + i + ".vtt");
        File exact = folder.newFile("episode.srt");
        var tracks = LocalSubtitleScanner.findFiles(video.getAbsolutePath());
        assertEquals(16, tracks.size());
        assertEquals(exact, tracks.get(0).file());
    }
}
