package com.fongmi.android.tv.playback.vod;

import android.app.Instrumentation;
import android.os.Bundle;
import android.util.AtomicFile;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Vod;
import java.lang.reflect.Proxy;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONObject;

/** Controller and isolated Keystore cache regression: no account calls or media playback. */
public final class ProgressiveDetailProbe extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void encryptedCacheRoundTrip() throws Exception {
        String isolated = "https://fixture.invalid/progressive-probe/" + UUID.randomUUID();
        String marker = "progressive-cache-marker-" + UUID.randomUUID();
        var constructor = QuarkAuthorization.class.getDeclaredConstructor(String.class, String.class);
        constructor.setAccessible(true);
        var fileField = QuarkAuthorization.class.getDeclaredField("file");
        fileField.setAccessible(true);
        QuarkAuthorization first = constructor.newInstance("https://fixture.invalid/api/authorizations/quark", isolated);
        AtomicFile authFile = (AtomicFile) fileField.get(first);
        AtomicFile cacheFile = new AtomicFile(new File(authFile.getBaseFile().getParentFile(), authFile.getBaseFile().getName() + ".playback"));
        try {
            check(first.playbackCache().length() == 0, "Isolated cache was not empty");
            first.playbackCache(new JSONObject().put("marker", marker));
            check(cacheFile.getBaseFile().isFile(), "Encrypted cache was not written to disk");
            check(!new String(cacheFile.readFully(), StandardCharsets.UTF_8).contains(marker), "Cache marker leaked in plaintext");
            QuarkAuthorization second = constructor.newInstance("https://fixture.invalid/api/authorizations/quark", isolated);
            check(marker.equals(second.playbackCache().getString("marker")), "New instance could not decrypt the stored cache");
        } finally {
            // Only this randomly named fixture file is removed; shared Keystore aliases remain.
            cacheFile.delete();
        }
    }

    @Override public void onStart() {
        Bundle output = new Bundle();
        try {
            List<String> calls = new ArrayList<>();
            VodPlaybackHost host = (VodPlaybackHost) Proxy.newProxyInstance(VodPlaybackHost.class.getClassLoader(), new Class<?>[]{VodPlaybackHost.class}, (proxy, method, args) -> {
                calls.add(method.getName());
                if (method.getName().equals("getVodKey")) return "fixture";
                if (method.getReturnType() == boolean.class) return false;
                if (method.getReturnType() == long.class) return 0L;
                if (method.getReturnType() == int.class) return 0;
                if (method.getReturnType() == String.class) return "";
                return null;
            });
            VodDataSource source = (VodDataSource) Proxy.newProxyInstance(VodDataSource.class.getClassLoader(), new Class<?>[]{VodDataSource.class}, (proxy, method, args) -> {
                throw new AssertionError("Directory update requested data: " + method.getName());
            });
            VodPlaybackState state = new VodPlaybackState();
            History history = new History();
            history.setKey("progressive-fixture");
            history.setVodName("测试影片");
            history.setPosition(12000);
            history.setRevSort(true);
            state.setHistory(history);
            Flag active = Flag.create("夸克", "01.mp4$quark-native:1");
            Episode playing = active.getEpisodes().get(0);
            active.setSelected(active);
            active.toggle(true, playing);
            state.setFlags(List.of(active));
            VodPlayRequest request = VodPlayRequest.create("fixture", active, playing);
            state.setPlayingRequest(request);
            VodPlayRequest preload = VodPlayRequest.create("fixture", active, Episode.create("02.mp4", "quark-native:2"));
            state.beginPreload(preload);
            VodPlaybackController controller = new VodPlaybackController(host, source, state);
            Flag scanned = Flag.create("夸克", "01.mp4$quark-native:1#02.mp4$quark-native:2");
            Vod update = new Vod();
            update.setFlags(List.of(scanned));
            controller.mergeDetailUpdate(update);
            controller.mergeDetailUpdate(update);
            check(state.getFlag() == active, "Active line object was replaced");
            check(active.getEpisodes().size() == 2, "Incremental merge duplicated episodes");
            check(state.getEpisode() == playing && playing.isSelected(), "Reverse merge changed active episode");
            check(state.getPlayingRequest() == request, "Playback request was replaced");
            check(state.getPreloadRequest() == preload, "Running preload was cleared");
            check(history.getPosition() == 12000, "Playback progress changed");
            Vod renamed = new Vod();
            renamed.setFlags(List.of(Flag.create("夸克", "renamed-01.mp4$quark-native:1#02.mp4$quark-native:2")));
            controller.mergeDetailUpdate(renamed);
            check(active.getEpisodes().size() == 2, "Same Quark URL was duplicated after a rename");
            check(state.getEpisode() == playing && playing.isSelected(), "Rename replaced or deselected the active episode");
            check(playing.getName().equals("renamed-01.mp4"), "Existing Quark episode name was not refreshed");
            check(state.getPlayingRequest() == request && state.getPreloadRequest() == preload && history.getPosition() == 12000, "Rename changed playback or preload state");
            check(calls.stream().allMatch(name -> List.of("getVodKey", "renderFlags", "renderEpisodes", "renderPlaybackMetadata").contains(name)), "Playback side effect: " + calls);
            encryptedCacheRoundTrip();
            output.putString("result", "PASS");
            output.putString("coverage", "incremental dedupe, Quark rename identity, reverse selection, active playback/preload preservation, isolated Android Keystore encrypted cache round-trip");
        } catch (Throwable error) {
            output.putString("result", "FAIL");
            output.putString("error", error.toString());
        }
        finish(0, output);
    }
}
