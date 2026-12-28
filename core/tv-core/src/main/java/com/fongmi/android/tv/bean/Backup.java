package com.fongmi.android.tv.bean;

import androidx.annotation.NonNull;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.config.feed.PluginConsent;
import com.fongmi.android.tv.db.AppDatabase;
import com.github.catvod.utils.Prefers;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.ToNumberPolicy;
import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Backup {

    @SerializedName("site")
    private List<Site> site;
    @SerializedName("live")
    private List<Live> live;
    @SerializedName("keep")
    private List<Keep> keep;
    @SerializedName("config")
    private List<Config> config;
    @SerializedName("history")
    private List<History> history;
    @SerializedName("prefers")
    private Map<String, ?> prefers;

    private static final String LIVE_SELECTION = "live.selected.id";

    public static Backup create() {
        synchronized (VodSubscriptions.class) {
            return AppDatabase.get().runInTransaction(Backup::snapshot);
        }
    }

    private static Backup snapshot() {
        Backup backup = new Backup();
        Map<String, Object> preferences = BackupPreferences.portable(Prefers.getPrefers().getAll());
        preferences.put(Config.VOD_SELECTION, Integer.toString(Config.vod().getId()));
        preferences.put(LIVE_SELECTION, LiveConfig.selected().getId());
        backup.setPrefers(preferences);
        backup.setSite(AppDatabase.get().getSiteDao().findAll());
        backup.setLive(AppDatabase.get().getLiveDao().findAll());
        backup.setKeep(AppDatabase.get().getKeepDao().findAll());
        backup.setConfig(AppDatabase.get().getConfigDao().findAll());
        backup.setHistory(AppDatabase.get().getHistoryDao().findAll());
        // The confirmed export needs the original subscription URLs, but never the fetched
        // configuration, request headers, player URLs or cached signed artwork.
        for (Config record : backup.getConfig()) {
            record.setJson(null);
            record.setLogo(null);
        }
        for (History record : backup.getHistory()) {
            record.setEpisodeUrl(null);
            record.setVodPic(null);
        }
        for (Keep record : backup.getKeep()) record.setVodPic(null);
        for (Live record : backup.getLive()) {
            // LiveConfig expects a third field. Keep the channel choice but let it resolve a fresh line.
            String[] fields = record.getKeep().split(AppDatabase.SYMBOL, 3);
            record.setKeep(fields.length < 2 ? null : fields[0] + AppDatabase.SYMBOL + fields[1] + AppDatabase.SYMBOL + "-");
        }
        return backup;
    }

    public static Backup objectFrom(String json) {
        try {
            Gson gson = new GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LAZILY_PARSED_NUMBER).create();
            Backup backup = gson.fromJson(json, Backup.class);
            return backup == null ? new Backup() : backup;
        } catch (Exception e) {
            return new Backup();
        }
    }

    public void restore() {
        validate();
        synchronized (VodSubscriptions.class) {
            var preferences = restoredPreferences();
            AppDatabase db = AppDatabase.get();
            db.runInTransaction(() -> {
                // Device and Track are local, never part of the archive.
                removeConflictingTracks(db);
                var sql = db.getOpenHelper().getWritableDatabase();
                for (String table : List.of("Site", "Live", "Keep", "Config", "History"))
                    sql.execSQL("DELETE FROM " + table);
                insert(db.getSiteDao().insert(site));
                insert(db.getLiveDao().insert(live));
                insert(db.getKeepDao().insert(keep));
                insert(db.getConfigDao().insert(config));
                insert(db.getHistoryDao().insert(history));
            });
            // Restore selections only after Room has committed. Do not import plugin decisions.
            if (!preferences.commit()) throw new IllegalStateException("备份数据已恢复，无法保存偏好设置");
            for (Config record : config) PluginConsent.forget(record.getId());
        }
    }

    private void removeConflictingTracks(AppDatabase db) {
        // On another device the same numeric ID can belong to an unrelated subscription.
        // Require an existing VOD history row, never infer ownership from a live URL's suffix.
        Map<Integer, String> restored = new HashMap<>();
        for (Config item : config) if (item.getType() == 0) restored.put(item.getId(), item.getUrl());
        var sql = db.getOpenHelper().getWritableDatabase();
        for (Config current : db.getConfigDao().findAll()) {
            int id = current.getId();
            String address = restored.get(id);
            if (current.getType() != 0 || current.isEmpty() || address == null || address.equals(current.getUrl())) continue;
            sql.execSQL("DELETE FROM Track WHERE `key` IN (SELECT `key` FROM History WHERE cid = ? AND `key` LIKE ?)",
                    new Object[]{id, "_%" + AppDatabase.SYMBOL + "_%" + AppDatabase.SYMBOL + id});
        }
    }

    private static void insert(List<Long> results) {
        // BaseDao uses INSERT OR IGNORE. A skipped row must abort the entire replacement.
        if (results.contains(-1L)) throw new IllegalArgumentException("备份中存在无效或重复的记录");
    }

    private void validate() {
        if (config == null || config.isEmpty() || site == null || live == null || keep == null
                || history == null || prefers == null) throw new IllegalArgumentException("备份不完整");
        Set<Integer> ids = new HashSet<>();
        for (Config record : config) {
            if (record == null || record.getId() <= 0 || record.isEmpty() || !ids.add(record.getId())
                    || record.getType() < -1 || record.getType() > 2)
                throw new IllegalArgumentException("备份订阅无效");
        }
        for (History item : history) validateKey(item.getKey(), item.getCid());
        for (Keep item : keep) if (item.getType() == 0) validateKey(item.getKey(), item.getCid());
    }

    private static void validateKey(String key, int cid) {
        if (key == null || !key.contains(AppDatabase.SYMBOL) || !key.endsWith(AppDatabase.SYMBOL + cid))
            throw new IllegalArgumentException("备份记录与订阅不匹配");
    }

    private android.content.SharedPreferences.Editor restoredPreferences() {
        var current = Prefers.getPrefers();
        var editor = current.edit().remove(Config.VOD_SELECTION).remove("config_0")
                .remove(LIVE_SELECTION).remove("config_1");
        for (String key : current.getAll().keySet()) {
            if (key.startsWith("vod.update.time.") || key.startsWith("vod.update.result.")) editor.remove(key);
        }
        BackupPreferences.portable(prefers).forEach((key, value) -> {
            if (value instanceof Boolean flag) editor.putBoolean(key, flag);
            else if (value instanceof Integer number) editor.putInt(key, number);
            else if (value instanceof Long number) editor.putLong(key, number);
            else if (value instanceof Float number) editor.putFloat(key, number);
            else if (value instanceof String text) editor.putString(key, text);
        });
        for (Config record : config) {
            int id = record.getId();
            String url = record.getUrl();
            if (record.getType() == 0) {
                if (Integer.toString(id).equals(prefers.get(Config.VOD_SELECTION))) {
                    editor.putString(Config.VOD_SELECTION, Integer.toString(id));
                } else if (!prefers.containsKey(Config.VOD_SELECTION) && url.equals(prefers.get("config_0"))) {
                    // Config.vod() applies the legacy manual-selection check to this URL.
                    editor.putString("config_0", url);
                }
            } else if (record.getType() == 1) {
                if (prefers.get(LIVE_SELECTION) instanceof Number selected && selected.intValue() == id)
                    editor.putInt(LIVE_SELECTION, id).putString("config_1", url);
                else if (!prefers.containsKey(LIVE_SELECTION) && url.equals(prefers.get("config_1")))
                    editor.putString("config_1", url);
            }
        }
        return editor;
    }

    public List<Site> getSite() {
        return site == null ? Collections.emptyList() : site;
    }

    public void setSite(List<Site> site) {
        this.site = site;
    }

    public List<Live> getLive() {
        return live == null ? Collections.emptyList() : live;
    }

    public void setLive(List<Live> live) {
        this.live = live;
    }

    public List<Keep> getKeep() {
        return keep == null ? Collections.emptyList() : keep;
    }

    public void setKeep(List<Keep> keep) {
        this.keep = keep;
    }

    public List<Config> getConfig() {
        return config == null ? Collections.emptyList() : config;
    }

    public void setConfig(List<Config> config) {
        this.config = config;
    }

    public List<History> getHistory() {
        return history == null ? Collections.emptyList() : history;
    }

    public void setHistory(List<History> history) {
        this.history = history;
    }

    public Map<String, ?> getPrefers() {
        return prefers == null ? new HashMap<>() : prefers;
    }

    public void setPrefers(Map<String, ?> prefers) {
        this.prefers = prefers;
    }

    @NonNull
    @Override
    public String toString() {
        return App.gson().toJson(this);
    }
}
