package com.fongmi.android.tv.player.extractor;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

import static org.junit.Assert.assertEquals;

public class StrmTest {
    private static final String ORIGINAL = "https://library.example/movie.strm";
    private static final String TARGET = "https://media.example/watch?id=1&v=a%20b";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private String resolve(int code, ResponseBody body) throws IOException {
        try (Response response = new Response.Builder().request(new Request.Builder().url(ORIGINAL).build())
                .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body).build()) {
            return Strm.httpTarget(response, ORIGINAL);
        }
    }

    @Test public void resolvesFirstLineWithoutFilenameHeader() throws IOException {
        assertEquals(TARGET, resolve(200, ResponseBody.create("\uFEFF  " + TARGET + "  \r\nignored", null)));
        assertEquals("http://example.org/movie", resolve(200, ResponseBody.create("http://example.org/movie", null)));
        String cdn = "https://cdn_1.media.example/movie.mp4";
        assertEquals(cdn, resolve(200, ResponseBody.create(cdn, null)));
    }

    @Test public void namedPlaylistsKeepTheirLiveStreamProtocols() throws IOException {
        for (String address : new String[]{"rtsp://stream.example:554/live", "rtmp://stream.example/live/1"}) {
            assertEquals(ORIGINAL, resolve(200, ResponseBody.create(address, null)));
            try (Response response = new Response.Builder().request(new Request.Builder().url(ORIGINAL).build())
                    .protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                    .header("Content-Disposition", "attachment; filename=live.STRM")
                    .body(ResponseBody.create(address, null)).build()) {
                assertEquals(address, Strm.httpTarget(response, ORIGINAL));
            }
        }
    }

    @Test public void ignoresHttpErrorsAndInvalidOrNonNetworkTargets() throws IOException {
        assertEquals(ORIGINAL, resolve(404, ResponseBody.create(TARGET, null)));
        for (String text : new String[]{"", "\n" + TARGET, "<html>error</html>", "#EXTM3U\n" + TARGET,
                "https://", "http:/a", "https://host:99999/a", "https://host/a b", "file:///movie",
                "content://example/movie", "magnet:?xt=example", "thunder://example", "ed2k://example"}) {
            assertEquals(text, ORIGINAL, resolve(200, ResponseBody.create(text, null)));
        }
    }

    @Test public void ignoresLargeBodiesEvenWithoutContentLength() throws IOException {
        String payload = TARGET + "\n" + "x".repeat(65536);
        assertEquals(ORIGINAL, resolve(200, ResponseBody.create(payload, null)));
        assertEquals(ORIGINAL, resolve(200, ResponseBody.create(new Buffer().writeUtf8(payload), null, -1)));
    }

    @Test public void localFilesStillAllowLocalMediaPaths() throws Exception {
        File file = folder.newFile("movie.strm");
        Files.writeString(file.toPath(), "\uFEFF/storage/My Movie.mp4\nignored");
        assertEquals("/storage/My Movie.mp4", new Strm().fetch(file.getAbsolutePath()));
        assertEquals("/storage/My Movie.mp4", new Strm().fetch("file://" + file.getAbsolutePath()));
    }
}
