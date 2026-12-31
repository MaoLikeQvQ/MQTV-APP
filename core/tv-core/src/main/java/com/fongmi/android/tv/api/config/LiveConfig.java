package com.fongmi.android.tv.api.config;

import com.fongmi.tv.core.TvCore;

import android.text.TextUtils;

import com.fongmi.android.tv.api.Decoder;
import com.fongmi.android.tv.api.LiveApi;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.api.parser.LiveParser;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Depot;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Rule;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.setting.LiveSetting;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.net.LiveNetwork;
import com.github.catvod.net.OkHttp;
import com.fongmi.tv.core.SubscriptionAddress;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Prefers;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public class LiveConfig extends BaseConfig {

    private static final String TAG = LiveConfig.class.getSimpleName();
    private static final String SELECTION = "live.selected.id";
    private static final int MAX_DEPOT_DEPTH = 8;

    private Live home;
    private List<Live> lives;
    private List<Rule> rules;
    private List<String> ads;

    public static LiveConfig get() {
        return Loader.INSTANCE;
    }

    public static String getUrl() {
        return get().getConfig().getUrl();
    }

    public static String getDesc() {
        return get().getConfig().getDesc();
    }

    public static String getResp() {
        return get().getHome().getCore().getResp();
    }

    public static int getHomeIndex() {
        return get().getLives().indexOf(get().getHome());
    }

    public static boolean isOnly() {
        return get().getLives().size() == 1;
    }

    public static boolean isEmpty() {
        return get().getHome().isEmpty();
    }

    public static boolean hasUrl() {
        return !TextUtils.isEmpty(getUrl());
    }

    public static void load(Config config, Callback callback) {
        get().clear().config(config).load(callback);
    }

    public LiveConfig init() {
        return config(defaultConfig());
    }

    /** Only an explicit choice may initiate a live subscription request on a new launch. */
    public static Config selected() {
        int id = Prefers.getInt(SELECTION, 0);
        String url = Prefers.getString("config_1");
        if (url.isEmpty()) return Config.create(LIVE);
        if (id > 0) {
            Config config = Config.find(id);
            if (config != null && config.getType() == LIVE && url.equals(config.getUrl())) return config;
        }
        Config legacy = AppDatabase.get().getConfigDao().find(url, LIVE);
        if (legacy != null && ("自定义直播".equals(legacy.getName())
                || SubscriptionAddress.isManualLegacy(legacy.getName(), legacy.getUrl(), url))) return legacy;
        return Config.create(LIVE);
    }

    /** Validate independently so a failed edit leaves the current groups, tokens and selection intact. */
    public static void select(String url) throws Exception {
        Config item = AppDatabase.get().getConfigDao().find(url, LIVE);
        if (item == null) item = Config.create(LIVE).url(url).name("自定义直播");
        LiveConfig candidate = new LiveConfig().config(item);
        TvCore.host().startServer();
        try {
            candidate.load(item);
            if (candidate.getLives().isEmpty()) throw new IllegalArgumentException("直播订阅没有可用频道");
            LiveApi.parse(candidate.getHome());
            if (!candidate.isLoaded()) throw new IllegalArgumentException("直播订阅没有可用频道");
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (Exception | LinkageError failure) {
            throw new IllegalArgumentException("直播订阅加载失败，请检查地址和频道格式");
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (item.getId() == 0 && item.insert().getId() <= 0) throw new IllegalStateException("无法保存直播订阅");
        item.setTime(System.currentTimeMillis());
        item.save();
        if (!Prefers.getPrefers().edit().putString("config_1", item.getUrl())
                .putInt(SELECTION, item.getId()).commit()) {
            throw new IllegalStateException("无法保存当前直播订阅");
        }
        Loader.INSTANCE = candidate;
        RuleConfig.get().invalidate();
        candidate.postEvent();
    }

    public LiveConfig config(Config config) {
        this.config = config;
        this.sync = !config.isEmpty() && config.getUrl().equals(VodConfig.getUrl());
        return this;
    }

    public LiveConfig clear() {
        ads = null;
        home = null;
        lives = null;
        rules = null;
        RuleConfig.get().invalidate();
        return this;
    }

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected Config defaultConfig() {
        return selected();
    }

    @Override
    protected void postEvent() {
        super.postEvent();
        ConfigEvent.live();
    }

    @Override
    protected void load(Config config) throws Exception {
        if (config == null || config.isEmpty()) throw new IllegalStateException("尚未添加直播订阅");
        // Retain the parent subscription. Child addresses must never delete or overwrite a VOD row.
        String address = UrlUtil.convert(config.getUrl());
        Set<String> seen = new HashSet<>();
        while (seen.size() < MAX_DEPOT_DEPTH && seen.add(address)) {
            Decoder.Content content = Decoder.getLive(address, TAG);
            String text = content.text();
            if (!Json.isObj(text)) {
                parseText(config, content, address);
                return;
            }
            JsonObject object = Json.parse(text).getAsJsonObject();
            if (object.has("msg")) throw new IllegalArgumentException("直播订阅返回错误");
            if (!object.has("urls")) {
                if (Json.safeListElement(object, "lives").isEmpty()) throw new IllegalArgumentException("未找到直播源");
                parseConfig(config, object);
                return;
            }
            List<Depot> items = Depot.arrayFrom(object.getAsJsonArray("urls").toString());
            if (items.isEmpty() || items.get(0).getUrl().isBlank()) throw new IllegalArgumentException("直播仓库为空");
            address = SubscriptionAddress.validate(UrlUtil.resolve(address, items.get(0).getUrl()));
        }
        throw new IllegalArgumentException("直播仓库存在循环或层级过多");
    }

    @Override
    protected boolean isLoaded() {
        return !getLives().isEmpty() && !getHome().getGroups().isEmpty();
    }

    @Override
    public synchronized void ensureLoaded() {
        try {
            if (isLoaded() || getConfig().isEmpty()) return;
            super.ensureLoaded();
            if (getLives().isEmpty()) return;
            LiveApi.parse(getHome());
            LiveApi.parseXml(getHome());
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    public void load() {
        if (sync || getConfig().isEmpty()) return;
        load(new Callback());
    }

    private void parseText(Config config, Decoder.Content content, String address) {
        Live live = new Live(UrlUtil.getName(address), address).sync();
        live.setNetwork(content.network());
        lives = new ArrayList<>(List.of(live));
        LiveParser.text(live, content.text());
        setHome(config, live, false);
    }

    private void parseConfig(Config config, JsonObject object) {
        initList(object);
        initLive(config, object);
    }

    public void parse(JsonObject object) {
        initLive(getConfig(), object);
    }

    private void initList(JsonObject object) {
        setRules(Rule.arrayFrom(fetchArray(object, "rules")));
        setAds(Json.safeListString(object, "ads"));
    }

    private void initLive(Config config, JsonObject object) {
        // A failed edit or a switch must never install a previous live source's rules globally.
        LiveNetwork network = LiveNetwork.create(Header.arrayFrom(fetchArray(object, "headers")),
                Proxy.arrayFrom(fetchArray(object, "proxy")), Json.safeListString(object, "hosts"));
        String spider = Json.safeString(object, "spider");
        try (OkHttp.Scope ignored = OkHttp.use(network.client())) {
            BaseLoader.get().parseJar(spider, false);
        }
        setLives(Json.safeListElement(object, "lives").stream().map(e -> Live.objectFrom(e, spider)).distinct().collect(Collectors.toCollection(ArrayList::new)));
        Map<String, Live> items = Live.findAll().stream().collect(Collectors.toMap(Live::getName, Function.identity()));
        getLives().forEach(live -> live.sync(items.get(live.getName())).setNetwork(network));
        setHome(config, getLives().isEmpty() ? new Live() : getLives().stream().filter(item -> item.getName().equals(config.getHome())).findFirst().orElse(getLives().get(0)), false);
    }

    public void setKeep(Channel channel) {
        if (home != null && !channel.getGroup().isHidden()) home.keep(channel).save();
    }

    public void applyKeepsToGroups(List<Group> items) {
        Set<String> key = Keep.getLive().stream().map(Keep::getKey).collect(Collectors.toSet());
        items.stream().filter(group -> !group.isKeep() && !group.isHidden())
                .flatMap(group -> group.getChannel().stream())
                .filter(channel -> key.contains(channel.getName()))
                .forEach(channel -> items.get(0).add(channel));
    }

    public int[] findKeepPosition(List<Group> items) {
        String[] splits = getHome().getKeep().split(AppDatabase.SYMBOL);
        if (splits.length < 3) return new int[]{1, 0};
        for (int i = 0; i < items.size(); i++) {
            Group group = items.get(i);
            if (group.getName().equals(splits[0])) {
                int j = group.find(splits[1]);
                if (j != -1) {
                    group.getChannel().get(j).setIndex(splits[2]);
                    return new int[]{i, j};
                }
            }
        }
        return new int[]{1, 0};
    }

    public int[] findByChannelNumber(String number, List<Group> items) {
        int num = Integer.parseInt(number);
        for (int i = 0; i < items.size(); i++) {
            int j = items.get(i).find(num);
            if (j != -1) return new int[]{i, j};
        }
        return new int[]{-1, -1};
    }

    public List<Live> getLives() {
        return lives == null ? lives = new ArrayList<>() : lives;
    }

    private void setLives(List<Live> lives) {
        this.lives = lives;
    }

    public List<Rule> getRules() {
        return rules == null ? Collections.emptyList() : rules;
    }

    private void setRules(List<Rule> rules) {
        this.rules = rules;
        RuleConfig.get().invalidate();
    }

    public List<String> getAds() {
        return ads == null ? Collections.emptyList() : ads;
    }

    private void setAds(List<String> ads) {
        this.ads = ads;
        RuleConfig.get().invalidate();
    }

    public Live getHome() {
        return home == null ? new Live() : home;
    }

    public void setHome(Live home) {
        setHome(getConfig(), home, true);
    }

    public Live getLive(String key) {
        return getLives().stream().filter(item -> item.getName().equals(key)).findFirst().orElse(new Live());
    }

    private void setHome(Config config, Live live, boolean save) {
        home = live;
        home.setSelected(true);
        config.setHome(home.getName());
        if (save) config.save();
        getLives().forEach(item -> item.setSelected(home));
        if (this == get() && !save && (home.isBoot() || LiveSetting.isBoot())) ConfigEvent.boot();
    }

    private static class Loader {
        static volatile LiveConfig INSTANCE = new LiveConfig();
    }
}
