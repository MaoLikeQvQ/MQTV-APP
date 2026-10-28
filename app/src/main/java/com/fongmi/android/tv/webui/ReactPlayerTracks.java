package com.fongmi.android.tv.webui;

import androidx.media3.common.Tracks;
import androidx.media3.ui.DefaultTrackNameProvider;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.player.track.TrackUtil;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Track identities include format so stale menus cannot select another track by index. */
public final class ReactPlayerTracks {
    private ReactPlayerTracks() {}
    private static String id(int group, int track, String format) {
        return group + ":" + track + ":" + com.github.catvod.utils.Util.base64(format);
    }
    public static JSONArray snapshot(PlayerManager player) throws JSONException {
        JSONArray result = new JSONArray();
        DefaultTrackNameProvider names = new DefaultTrackNameProvider(App.get().getResources());
        java.util.List<Tracks.Group> groups = player.getCurrentTracks().getGroups();
        for (int i = 0; i < groups.size(); i++) {
            Tracks.Group group = groups.get(i);
            for (int j = 0; j < group.length; j++) {
                String format = TrackUtil.describeFormat(group.getTrackFormat(j));
                result.put(new JSONObject().put("id", id(i, j, format)).put("type", group.getType())
                        .put("name", names.getTrackName(group.getTrackFormat(j)))
                        .put("selected", group.isTrackSelected(j)).put("enabled", group.isTrackSupported(j)));
            }
        }
        return result;
    }
    public static void select(PlayerManager player, String identity) {
        DefaultTrackNameProvider names = new DefaultTrackNameProvider(App.get().getResources());
        java.util.List<Tracks.Group> groups = player.getCurrentTracks().getGroups();
        for (int i = 0; i < groups.size(); i++) {
            Tracks.Group group = groups.get(i);
            for (int j = 0; j < group.length; j++) {
                String format = TrackUtil.describeFormat(group.getTrackFormat(j));
                if (identity.equals(id(i, j, format)) && group.isTrackSupported(j)) {
                    Track track = new Track(group.getType(), names.getTrackName(group.getTrackFormat(j)), format);
                    track.setSelected(!group.isTrackSelected(j));
                    player.setTrack(track.key(player.getKey()).save());
                    return;
                }
            }
        }
        throw new IllegalArgumentException("轨道已改变，请重新选择");
    }
}
