package com.fongmi.android.tv.api.config;

import com.fongmi.tv.core.TvCore;

import com.fongmi.android.tv.api.config.feed.FeedHttp;
import com.fongmi.android.tv.api.config.feed.PluginConsent;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.tv.core.SubscriptionAddress;
import com.fongmi.tv.core.feed.ResourceFeed;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.List;

/** Coordinates selection, persisted snapshots and the single active playback context. */
public final class VodSubscriptions {
    private VodSubscriptions() {}

    private static final int REMOVED_VOD = -1;
    private static volatile long revision;
    private static boolean loaded;

    public static long revision() { return revision; }

    public static Config require(int id) {
        Config config = Config.find(id);
        if (config == null || config.getType() != 0 || config.isEmpty())
            throw new IllegalArgumentException("点播订阅不存在");
        return config;
    }

    public static synchronized void reset() {
        revision++;
        loaded = false;
        VodConfig.get().clear().config(Config.create(0));
        MobileHomeFeed.invalidateRuntime();
    }

    public static synchronized void prepare() throws Exception {
        if (loaded) return;
        Config selected = Config.vod();
        if (selected.isEmpty()) {
            reset();
            loaded = true;
            return;
        }
        String saved = selected.snapshot();
        if (saved != null && !saved.isBlank()) {
            try {
                publish(selected, JsonParser.parseString(saved).getAsJsonObject());
                return;
            } catch (Exception invalidSnapshot) {
                // A pre-migration record may contain raw JSON. Verify before replacing it.
            }
        }
        fetch(selected, true, new FeedHttp("subscription-init")).apply();
    }

    /** A validated snapshot stays native and cannot select or persist anything until accepted. */
    public interface Prepared {
        void apply() throws Exception;
    }

    public static synchronized void save(int id, String address, String name) throws Exception {
        verifySave(id, address, name, new FeedHttp("subscription-save")).apply();
    }

    public static synchronized Prepared verifySave(int id, String address, String name, FeedHttp feed) throws Exception {
        String url = SubscriptionAddress.validate(address);
        Config existing = AppDatabase.get().getConfigDao().find(url, 0);
        if (existing != null && id > 0 && existing.getId() != id)
            throw new IllegalArgumentException("订阅地址已存在，请选择已有订阅");
        Config candidate = id > 0 ? require(id) : existing == null ? Config.create(0) : existing;
        if (!url.equals(candidate.getUrl())) {
            if (id > 0 && removed(url) != null)
                throw new IllegalArgumentException("该地址已有历史记录，请通过添加订阅恢复");
            candidate.url(url).json(null);
            candidate.setHome(null);
            candidate.setParse(null);
        }
        candidate.name(SubscriptionAddress.displayName(name, url));
        return fetch(candidate, true, feed);
    }

    public static synchronized void activate(int id) throws Exception {
        verifyActivation(id, new FeedHttp("subscription-activate")).apply();
    }

    public static synchronized Prepared verifyActivation(int id, FeedHttp feed) throws Exception {
        Config candidate = require(id);
        SubscriptionAddress.validate(candidate.getUrl());
        String saved = candidate.snapshot();
        if (saved == null || saved.isBlank()) {
            return fetch(candidate, true, feed);
        }
        JsonObject snapshot = JsonParser.parseString(saved).getAsJsonObject();
        return prepared(candidate, snapshot, true, false);
    }

    public static synchronized void refresh(int id) throws Exception {
        verifyRefresh(id, new FeedHttp("subscription-refresh")).apply();
    }

    public static synchronized Prepared verifyRefresh(int id, FeedHttp feed) throws Exception {
        Config candidate = require(id);
        return fetch(candidate, Config.vod().getId() == id, feed);
    }

    private static Prepared fetch(Config candidate, boolean activate, FeedHttp feed) throws Exception {
        JsonObject snapshot;
        try {
            snapshot = VodConfig.refreshSnapshot(candidate, feed);
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (Exception error) {
            if (candidate.getId() > 0) ResourceUpdates.record(candidate.getId(), false);
            throw new IOException(error instanceof java.net.UnknownHostException ? "无法连接订阅服务器，请检查网络"
                    : error instanceof java.net.SocketTimeoutException ? "订阅请求超时，请重试"
                    : "订阅加载失败，请检查地址、资源格式和子仓是否可用");
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return prepared(candidate, snapshot, activate, true);
    }

    private static Prepared prepared(Config candidate, JsonObject snapshot, boolean activate, boolean fetched) {
        long version = revision;
        return () -> {
            synchronized (VodSubscriptions.class) {
                if (version != revision) throw new IllegalArgumentException("订阅已变化，请重新验证");
                commit(candidate, snapshot, activate);
                if (fetched) ResourceUpdates.record(candidate.getId(), true);
            }
        };
    }

    private static void commit(Config candidate, JsonObject snapshot, boolean activate) throws Exception {
        if (!snapshot.has("sites") || !snapshot.get("sites").isJsonArray())
            throw new IOException("订阅缺少站点列表，请刷新");
        candidate.storeSnapshot(snapshot.toString());
        if (activate) candidate.setTime(System.currentTimeMillis());
        Config previous = VodConfig.get().getConfig();
        try {
            AppDatabase.get().runInTransaction(() -> {
                persist(candidate);
                if (activate) publish(candidate, snapshot);
                else PluginConsent.read(candidate, snapshot);
                return null;
            });
            if (activate) Config.selectVod(candidate);
        } catch (Exception error) {
            if (activate) {
                reset();
                if (!previous.isEmpty() && previous.snapshot() != null)
                    publish(previous, JsonParser.parseString(previous.snapshot()).getAsJsonObject());
            }
            throw new IOException("订阅验证或保存失败，已保留原配置");
        }
    }

    private static Config removed(String url) {
        return AppDatabase.get().getConfigDao().find(ResourceFeed.digest(url), REMOVED_VOD);
    }

    /** Called inside the transaction, after download and validation. A failed add leaves the old ID dormant. */
    private static void persist(Config candidate) {
        var dao = AppDatabase.get().getConfigDao();
        if (candidate.getId() == 0) {
            Config archived = removed(candidate.getUrl());
            if (archived == null) {
                if (candidate.insert().getId() <= 0) throw new IllegalStateException("订阅地址已存在");
                return;
            }
            candidate.setId(archived.getId());
            PluginConsent.forget(candidate.getId());
        } else {
            require(candidate.getId());
        }
        // BaseDao's single-row update replaces conflicting rows. The list overload aborts instead.
        dao.update(List.of(candidate));
    }

    private static void publish(Config config, JsonObject snapshot) throws Exception {
        TvCore.host().startServer();
        VodConfig.get().applySnapshot(config, snapshot);
        revision++;
        MobileHomeFeed.invalidateRuntime();
        loaded = true;
    }

    public static synchronized void remove(int id) {
        Config record = require(id);
        boolean current = Config.vod().getId() == id;
        // Keep the ID used by history and favorites. Never retain an address, name, payload or selection.
        Config archived = Config.create(REMOVED_VOD).url(ResourceFeed.digest(record.getUrl()));
        archived.setId(id);
        AppDatabase.get().getConfigDao().update(List.of(archived));
        PluginConsent.forget(id);
        ResourceUpdates.forget(id);
        if (current) {
            Config.selectVod(Config.create(0));
            reset();
            loaded = true;
        }
    }
}
