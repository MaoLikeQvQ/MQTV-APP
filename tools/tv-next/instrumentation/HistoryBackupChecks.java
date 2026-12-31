package com.fongmi.android.tv.probe;

import com.fongmi.android.tv.bean.Backup;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.playback.vod.VodHistoryPolicy;
import com.fongmi.android.tv.setting.Setting;
import com.github.catvod.utils.Prefers;

import java.util.HashMap;
import java.util.List;

/** Uses only SubscriptionProbe's isolated emulator, synthetic subscriptions and Room database. */
final class HistoryBackupChecks {
    private static final String SENSITIVE = "private-runtime-marker";
    private static final String PREFERENCE = "probe.runtime.credential";

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static History row(int cid, String site) {
        History item = new History();
        item.setCid(cid);
        item.setKey(site + AppDatabase.SYMBOL + "movie" + AppDatabase.SYMBOL + cid);
        item.setVodName("同名测试");
        item.setVodRemarks("01");
        item.setCreateTime(System.currentTimeMillis());
        item.setDuration(100000L);
        item.setPosition(50000L);
        item.setEpisodeUrl("https://media.invalid/" + SENSITIVE);
        item.setVodPic("https://cover.invalid/" + SENSITIVE);
        return item;
    }

    static void run(int first, int second) {
        AppDatabase db = AppDatabase.get();
        boolean incognito = Setting.isIncognito();
        Setting.putIncognito(false);
        History original = row(first, "source-a").save();
        History delayed = row(second, "source-a").save();
        History sibling = row(first, "source-b");
        String key = original.getKey();
        String liveKey = "https://live.invalid/feed@@@line@@@" + first;
        new Track(1, "fixture", "audio").key(key).save();
        new Track(1, "fixture", "audio").key(delayed.getKey()).save();
        new Track(1, "fixture", "audio").key(liveKey).save();
        Prefers.put(PREFERENCE, SENSITIVE);
        Live channel = new Live("fixture-live", "");
        channel.setKeep("news@@@channel@@@https://live.invalid/" + SENSITIVE);
        db.getLiveDao().insert(channel);
        try {
            delayed.copy().merge().save();
            check(History.find(key) != null && Track.find(key).size() == 1, "delayed save crossed subscription");
            sibling.setPosition(-1L);
            sibling.findEpisode(List.of(Flag.create("test", "01$https://media.invalid/01")));
            check(sibling.getPosition() < 0, "episode resumed from another site");
            sibling.setPosition(8000L);
            sibling.merge().save();
            check(History.find(key) != null && Track.find(key).size() == 1, "same title crossed site");
            History wrongOwner = original.copy();
            wrongOwner.setCid(second);
            wrongOwner.delete();
            check(Track.find(key).size() == 1, "failed history deletion erased another track");

            Setting.putIncognito(true);
            Vod video = new Vod();
            video.setName(original.getVodName());
            VodHistoryPolicy policy = new VodHistoryPolicy();
            History privateCopy = policy.findOrCreate(key, "", video);
            privateCopy.setPosition(12000L);
            policy.saveCurrent(privateCopy);
            check(History.find(key).getPosition() == 50000L && Track.find(key).size() == 1, "private playback changed progress or tracks");
            Setting.putIncognito(false);

            Config source = Config.find(first);
            String snapshot = source.getJson();
            check(snapshot != null && !snapshot.isEmpty(), "test requires a cached configuration");
            Backup backup = Backup.create();
            String encoded = backup.toString();
            check(!encoded.contains(SENSITIVE), "runtime data in export");
            check(backup.getLive().stream().anyMatch(c -> c.getKeep().startsWith("news@@@channel@@@")), "live channel lost");
            check(backup.getConfig().stream().allMatch(c -> c.getJson() == null), "snapshot in export");
            check(backup.getConfig().stream().anyMatch(c -> source.getUrl().equals(c.getUrl())), "subscription URL omitted");
            check(snapshot.equals(Config.find(first).getJson()) && History.find(key).getEpisodeUrl().contains(SENSITIVE),
                    "creating a backup changed live state");

            // Fail the last table insert. The preceding table deletions and inserts must all roll back.
            Backup broken = Backup.objectFrom(encoded);
            broken.getConfig().stream().filter(c -> c.getId() == first).findFirst().orElseThrow()
                    .setUrl("https://other.invalid/feed");
            broken.getHistory().add(broken.getHistory().get(0).copy());
            broken.setPrefers(java.util.Map.of(Config.VOD_SELECTION, Integer.toString(second)));
            try {
                broken.restore();
                throw new AssertionError("accepted duplicate history");
            } catch (IllegalArgumentException expected) {
                check(snapshot.equals(Config.find(first).getJson()) && Config.vod().getId() == first, "partial restore or selection changed");
                check(History.find(key).getEpisodeUrl().contains(SENSITIVE) && Track.find(key).size() == 1, "failed restore damaged history");
                check(db.getKeepDao().getVod().size() == 1, "failed restore lost favorite");
            }

            Backup legacy = Backup.objectFrom(encoded);
            legacy.setConfig(db.getConfigDao().findAll());
            var oldSettings = new HashMap<String, Object>(legacy.getPrefers());
            oldSettings.put(PREFERENCE, "untrusted-runtime-value");
            legacy.setPrefers(oldSettings);
            original.delete();
            check(Track.find(key).isEmpty(), "deleted history retained its selected track");
            Backup.objectFrom(encoded).restore();
            check(Config.vod().getId() == first && source.getUrl().equals(Config.find(first).getUrl()), "portable restore lost subscription");
            check(History.find(key).getPosition() == 50000L && History.find(key).getEpisodeUrl().isEmpty(), "portable restore lost progress");
            new Track(1, "fixture", "audio").key(key).save();
            Backup collision = Backup.objectFrom(encoded);
            collision.getConfig().stream().filter(c -> c.getId() == first).findFirst().orElseThrow()
                    .setUrl("https://other.invalid/feed");
            collision.restore();
            check(Track.find(key).isEmpty(), "different subscription inherited track with the same numeric ID");
            check(Track.find(delayed.getKey()).size() == 1, "unchanged subscription lost track");
            check(Track.find(liveKey).size() == 1, "live track removed by matching suffix");
            legacy.restore();
            check(snapshot.equals(Config.find(first).getJson()), "legacy snapshot not restored");
            check(SENSITIVE.equals(Prefers.getString(PREFERENCE)), "legacy runtime preference imported");
        } finally {
            original.delete();
            delayed.delete();
            sibling.delete();
            Track.delete(liveKey);
            Setting.putIncognito(incognito);
            Prefers.remove(PREFERENCE);
            db.getOpenHelper().getWritableDatabase().execSQL("DELETE FROM Live WHERE name = ?", new Object[]{channel.getName()});
        }
    }
}
