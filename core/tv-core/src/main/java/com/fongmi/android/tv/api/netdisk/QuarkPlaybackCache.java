package com.fongmi.android.tv.api.netdisk;

import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.setting.Setting;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.IOException;

/** 完整扫描快照与选集身份独立于临时播放会话，重启后仍可复用。 */
final class QuarkPlaybackCache {
    private static QuarkAuthorization owner;
    private static JSONObject values;
    private static String revision;

    private static void load() throws IOException {
        QuarkAuthorization current = QuarkAuthorization.get();
        String currentRevision = current.playbackCacheRevision();
        if (current != owner || values == null || !currentRevision.equals(revision)) {
            values = current.playbackCache();
            owner = current;
            revision = currentRevision;
        }
    }

    static synchronized JSONObject get(String key) throws IOException {
        if (Setting.isIncognito()) return null;
        load();
        JSONObject item = values.optJSONObject(key);
        try { return item == null ? null : new JSONObject(item.toString()); }
        catch (Exception e) { throw new IOException("夸克选集缓存格式无效"); }
    }

    static synchronized void put(String key, JSONObject value) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
        if (Setting.isIncognito()) return;
        load();
        try {
            JSONObject next = new JSONObject(values.toString());
            if (key.startsWith("share:") && next.optJSONObject(key) != null)
                value = mergeShare(next.getJSONObject(key), value);
            next.remove(key);
            next.put(key, value);
            while (next.length() > 128 || next.length() > 1 && next.toString().length() > 12 * 1024 * 1024)
                next.remove(next.keys().next());
            owner.playbackCache(next, revision);
            values = next;
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法保存夸克选集缓存"); }
    }

    /** Multiple source details can reference one share; commit against the latest snapshot. */
    private static JSONObject mergeShare(JSONObject previous, JSONObject incoming) throws Exception {
        JSONObject merged = new JSONObject(incoming.toString());
        JSONObject episodes = new JSONObject();
        JSONArray order = new JSONArray();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (JSONObject snapshot : new JSONObject[]{previous, incoming}) {
            JSONArray sequence = snapshot.optJSONArray("order");
            JSONObject items = snapshot.optJSONObject("episodes");
            if (sequence == null || items == null) continue;
            for (int i = 0; i < sequence.length(); i++) {
                String id = sequence.getString(i);
                if (!items.has(id)) continue;
                if (seen.add(id)) order.put(id);
                episodes.put(id, items.getJSONObject(id));
            }
        }
        return merged.put("episodes", episodes).put("order", order);
    }

    static synchronized JSONObject findEpisode(String account, String id) throws IOException {
        if (Setting.isIncognito()) return null;
        load();
        for (var keys = values.keys(); keys.hasNext();) {
            JSONObject value = values.optJSONObject(keys.next());
            if (value == null || !account.equals(value.optString("account"))) continue;
            JSONObject episodes = value.optJSONObject("episodes");
            if (episodes != null && episodes.has(id)) return episodes.optJSONObject(id);
        }
        return null;
    }

    static synchronized JSONObject resumeEpisodes(String account, String share) throws IOException {
        JSONObject result = new JSONObject();
        if (Setting.isIncognito()) return result;
        load();
        try {
            for (var keys = values.keys(); keys.hasNext();) {
                String key = keys.next();
                if (!key.startsWith("selected:")) continue;
                JSONObject snapshot = values.optJSONObject(key);
                if (snapshot == null || !account.equals(snapshot.optString("account"))) continue;
                JSONObject items = snapshot.optJSONObject("episodes");
                if (items == null) continue;
                for (var ids = items.keys(); ids.hasNext();) {
                    String id = ids.next();
                    JSONObject item = items.optJSONObject(id);
                    if (item != null && share.equals(item.optString("share"))) result.put(id, item);
                }
            }
            return result;
        } catch (Exception e) { throw new IOException("无法恢复夸克观看选集"); }
    }
}
