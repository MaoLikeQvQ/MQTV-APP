package com.fongmi.android.tv.webui.service;

import com.fongmi.tv.core.TvCore;

import android.app.Activity;
import android.net.Uri;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.ResourceUpdateJob;
import com.fongmi.android.tv.api.config.NetdiskAccess;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.model.VodDetails;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Map;
import java.util.function.BiConsumer;

/** Background-only application operations shared by all React device layouts. */
public final class NativeAppService implements AutoCloseable {
    public record ImageRequest(String url, Map<String,String> headers) {}
    private static final Object CONFIG_LOCK=new Object();
    private static volatile boolean restoring;
    // Local reads must not queue behind a network request holding CONFIG_LOCK.
    private static final Object HISTORY_LOCK = new Object();
    private final NativeAuthorizationService authorization=new NativeAuthorizationService();
    private final NativeVideoMapper mapper=new NativeVideoMapper();
    private final NativeSearchService search;
    private final NativeSubscriptions subscriptions = new NativeSubscriptions();
    private final NativeOfflineService offline = new NativeOfflineService();
    private final NativeHomeService home = new NativeHomeService();
    private final NativeBackupService backups=new NativeBackupService();
    private final NativeLiveService live=new NativeLiveService();
    private final BiConsumer<String,JSONObject> events;
    private volatile boolean closed;
    public NativeAppService(Activity activity,BiConsumer<String,JSONObject> events) {
        java.util.Objects.requireNonNull(activity);
        this.events=(name,data)->{if(!closed)events.accept(name,data);};
        search=new NativeSearchService(mapper,this.events);
    }
    public ImageRequest image(String token) { return closed?null:mapper.image(token); }
    /** Called on the UI thread, with the same foreground check as other platform actions. */
    public JSONObject openAuthorization(Activity activity, JSONObject params) throws Exception {
        requireAvailable();
        return authorization.open(activity, params);
    }
    /** Native-only file picker result; never exposed as a bridge action accepting file paths. */
    public JSONObject importLive(Uri uri) throws Exception {
        synchronized(CONFIG_LOCK){requireAvailable();return live.importFile(uri);}
    }
    public String originalPicture(String proxy) {return closed?"":mapper.originalPicture(proxy);}
    public com.fongmi.android.tv.bean.Channel liveChannel(String token) {
        synchronized(CONFIG_LOCK){requireAvailable();return live.channel(token);}
    }
    /** File paths are only passed to the native player. */
    public Uri offlineFile(JSONObject params) throws Exception {
        synchronized (CONFIG_LOCK) {
            requireAvailable();
            return offline.localFile(params);
        }
    }

    public JSONObject execute(String action,JSONObject params) throws Exception {
        if(params==null)params=new JSONObject();
        if(action.startsWith("authorization.")){
            requireAvailable();
            try {
                JSONObject result=authorization.execute(action,params);
                if("authorization.code".equals(action) || ("authorization.refresh".equals(action) && !result.optBoolean("local")) || ("authorization.qr.poll".equals(action) && "verified".equals(result.optString("state")))) search.authorizationChanged();
                return result;
            }
            catch (java.io.IOException error) {
                String message = error.getMessage();
                if (message == null || message.contains("://") || message.contains("\n")) message = "授权请求失败，请检查网络后重试；当前授权保留";
                throw new IllegalArgumentException(message);
            }
        }
        // Search reserves its identity before potentially slow configuration initialization.
        if("search.terms".equals(action)){
            requireAvailable();
            return Config.vod().isEmpty() ? new JSONObject().put("items",new JSONArray()) : searchTerms(params);
        }
        if("search.history".equals(action)){requireAvailable();return new JSONObject().put("items",com.fongmi.android.tv.search.RecentSearches.list());}
        if("search.history.clear".equals(action)){requireAvailable();return new JSONObject().put("items",com.fongmi.android.tv.search.RecentSearches.clear());}
        if("search.start".equals(action)){
            requireAvailable();
            String keyword=NativeAppInput.text(params.opt("keyword"),"keyword",128).trim();
            com.fongmi.android.tv.search.RecentSearches.add(keyword);
            return search.start(params,this::requireSubscription);
        }
        if("search.snapshot".equals(action)){requireAvailable();return search.snapshot(params);}
        if ("subscription.cancel".equals(action)) { requireAvailable(); return subscriptions.cancel(params); }
        if("search.cancel".equals(action)){requireAvailable();return search.cancel(params);}
        if("settings.get".equals(action)){requireAvailable();return NativeSettingsService.get();}
        if("settings.set".equals(action)){requireAvailable();return NativeSettingsService.set(params);}
        if("resources.status".equals(action)){requireAvailable();return resourceStatus();}
        if ("library.status".equals(action)) {
            requireAvailable();
            return NativeLibraryTools.status(com.fongmi.android.tv.App.get());
        }
        if ("history.list".equals(action)) {
            synchronized (HISTORY_LOCK) {
                requireAvailable();
                long revision = VodSubscriptions.revision();
                JSONObject result = history();
                if (revision != VodSubscriptions.revision()) throw new IllegalStateException("订阅已切换");
                return result;
            }
        }
        if("backup.list".equals(action)){requireAvailable();return backups.list();}
        synchronized(CONFIG_LOCK) {
            requireAvailable();
            return executeLocked(action,params);
        }
    }
    private JSONObject searchTerms(JSONObject params) throws Exception {
        String keyword = params.optString("keyword", "").trim();
        if (keyword.length() > 200) throw new IllegalArgumentException("搜索关键词过长");
        String cached = keyword.isEmpty() ? com.fongmi.android.tv.setting.Setting.getHot() : "";
        String body = cached;
        String warning = "";
        try {
            String url = keyword.isEmpty() ? "https://api.web.360kan.com/v1/rank?cat=1"
                    : "https://suggest.video.iqiyi.com/?if=mobile&key=" + Uri.encode(keyword);
            Map<String, String> headers = keyword.isEmpty() ? Map.of("Referer", "https://www.360kan.com/rank/general") : Map.of();
            try (okhttp3.Response response = com.github.catvod.net.OkHttp.newCall(url, headers).execute()) {
                if (!response.isSuccessful() || response.body() == null) throw new java.io.IOException("热词服务暂不可用");
                body = response.body().string();
                if (com.fongmi.android.tv.bean.Word.objectFrom(body).getData().isEmpty()) throw new java.io.IOException("暂无推荐词");
                if (keyword.isEmpty()) com.fongmi.android.tv.setting.Setting.putHot(body);
            }
        } catch (Exception error) {
            body = cached;
            warning = keyword.isEmpty() ? "热词暂时无法更新" : "关键词联想暂不可用";
        }
        JSONArray items = new JSONArray();
        for (var word : com.fongmi.android.tv.bean.Word.objectFrom(body).getData()) {
            if (!word.getTitle().isBlank() && items.length() < 30) items.put(word.getTitle());
        }
        return new JSONObject().put("items", items).put("warning", warning);
    }

    private void requireAvailable() {
        if(closed)throw new IllegalStateException("Application service closed");
        if(restoring)throw new IllegalArgumentException("备份仍在恢复，请完成后重试");
    }
    private JSONObject executeLocked(String action,JSONObject params) throws Exception {
        return switch(action) {
            case "bootstrap" -> bootstrap();
            case "backup.create" -> backups.create(params);
            case "backup.restore" -> restore(params);
            case "offline.enqueue", "offline.retry" -> {
                requireSubscription();
                yield offline.execute(action, params);
            }
            // Already downloaded content remains accessible without a network refresh.
            case "offline.list", "offline.status", "offline.cancel", "offline.delete" ->
                    offline.execute(action, params);
            case "live.groups" -> live.groups();
            case "live.channels" -> live.channels(params);
            case "live.unlock" -> live.unlock(params);
            case "live.configure" -> live.configure(params);
            case "home.load" -> { requireSubscription(); yield home.load(params, mapper); }
            case "detail.load" -> detail(params);
            case "detail.state" -> detailState(params);
            case "history.delete" -> deleteHistory(params);
            case "favorites.list" -> favorites();
            case "favorites.set" -> favorite(params);
            case "subscription.list" -> NativeSubscriptions.list();
            case "subscription.verify" -> subscriptions.verify(params);
            case "subscription.add", "subscription.edit", "subscription.activate", "subscription.trust", "subscription.refresh",
                    "subscription.remove", "subscription.commit", "config.set", "resources.update" -> changeSubscription(action, params);
            case "sites.select" -> selectSite(params);
            default -> throw new IllegalArgumentException("Unsupported application action: "+action);
        };
    }
    private JSONObject restore(JSONObject params) throws Exception {
        return backups.restore(params,()->{
            synchronized (HISTORY_LOCK) { restoring=true; }
            search.reset();
        },restored->{
            try {
                if(restored) {
                    search.reset();live.close();mapper.clear();
                    VodSubscriptions.reset();
                    syncRefreshJob();
                    com.fongmi.android.tv.api.config.LiveConfig.get().clear().init();
                }
            } finally {restoring=false;}
        });
    }
    private static void syncRefreshJob() {
        try {
            ResourceUpdateJob.schedule(App.get());
        } catch (RuntimeException unsupported) {
            // A restricted scheduler must not turn a successful subscription change into a failure.
            android.util.Log.w("NativeAppService", "Periodic resource refresh unavailable");
        }
    }

    private JSONObject bootstrap() throws Exception {
        boolean ready=true;
        try { prepare(); } catch(Exception error) {
            if(error instanceof InterruptedException)throw error;
            ready=false;android.util.Log.w("NativeAppService","Resource initialization failed");
        }
        syncRefreshJob();
        JSONObject config = NativeSubscriptions.configuration();
        return new JSONObject().put("ready",ready).put("configured",config.getBoolean("configured"))
                .put("error",ready?"":"资源初始化失败，可更新资源、修改配置后重试")
                .put("updateEnabled", com.fongmi.android.tv.update.UpdateService.enabled())
                .put("authorizationEnabled",true)
                .put("version",TvCore.options().versionName()).put("versionCode",TvCore.options().versionCode())
                .put("channels",home.channels()).put("config",config).put("settings",NativeSettingsService.get());
    }
    private void prepare() throws Exception {
        synchronized (CONFIG_LOCK) {
            requireAvailable();
            VodSubscriptions.prepare();
        }
    }
    private void requireSubscription() throws Exception {
        prepare();
        if (VodConfig.get().getConfig().isEmpty()) throw new IllegalArgumentException("请先添加点播订阅");
        if (VodConfig.get().getSites().isEmpty()) throw new IllegalArgumentException("当前订阅暂无可用站点");
    }
    private JSONObject changeSubscription(String action, JSONObject params) throws Exception {
        long before = VodSubscriptions.revision();
        try {
            if ("resources.update".equals(action)) ResourceUpdates.refresh();
            else subscriptions.change(action, params);
        } finally {
            if (before != VodSubscriptions.revision()) {
                syncRefreshJob();
                search.reset();
                mapper.clear();
            }
        }
        if ("resources.update".equals(action)) return resourceStatus();
        if ("config.set".equals(action)) return NativeSubscriptions.configuration();
        return NativeSubscriptions.list().put("channels", home.channels());
    }
    private JSONObject selectSite(JSONObject params) throws Exception {
        requireSubscription();
        String key=NativeAppInput.text(params.opt("siteKey"),"siteKey",512);
        Site site=VodConfig.get().getSites().stream().filter(item->item.getKey().equals(key)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("站点不在当前配置中"));
        VodConfig.get().setHome(site);
        return NativeSubscriptions.configuration();
    }
    private Site requireSite(JSONObject params) throws Exception {
        prepare();
        String key=NativeAppInput.text(params.opt("siteKey"),"siteKey",512);
        if(params.has("cid"))NativeAppInput.currentConfig(params.opt("cid"),VodConfig.getCid());
        Site site=VodConfig.get().getSite(key);
        if(site.isEmpty())throw new IllegalArgumentException("站点不存在或资源已更新，请重新搜索");
        return site;
    }
    /** Resolve a resume from the local library. The player can then recover an unavailable detail. */
    public JSONObject resumeVideo(JSONObject params) throws Exception {
        synchronized (CONFIG_LOCK) {
            requireAvailable();
            Site site = requireSite(params);
            int cid = NativeAppInput.currentConfig(params.opt("cid"), VodConfig.getCid());
            String id = NativeAppInput.text(params.opt("vodId"), "vodId", 8192);
            History saved = History.find(key(site.getKey(), id, cid));
            if (saved == null || !saved.canSave() || saved.getCid() != cid
                    || !site.getKey().equals(saved.getSiteKey()) || !id.equals(saved.getVodId())
                    || !NetdiskAccess.sourceAllowed(site.getName(), site.getKey(), site.getApi())) return null;
            return mapper.video(saved);
        }
    }

    private Vod loadVideo(JSONObject params,Site site) throws Exception {
        String id=NativeAppInput.text(params.opt("vodId"),"vodId",8192);
        Result result=VodDetails.load(site.getKey(),id).result();
        Vod video=result.getList().stream().filter(item->id.equals(item.getId())).findFirst()
                .orElseThrow(()->new IllegalStateException("影片详情不可用"));
        video.setSite(site);
        return video;
    }
    private JSONObject detail(JSONObject params) throws Exception {
        Site site = requireSite(params);
        Vod video = loadVideo(params, site);
        JSONArray sources = new JSONArray();
        boolean netdisk = com.fongmi.android.tv.api.policy.SourcePolicy.netdiskSource(
                site.getName(), site.getKey(), site.getApi());
        for (Flag flag : video.getFlags()) {
            JSONArray episodes = new JSONArray();
            for (var episode : flag.getEpisodes()) {
                String id = episode.stableId(site.getKey(), video.getId(), flag.getFlag());
                episodes.put(new JSONObject().put("id", id).put("name", episode.getName()));
            }
            sources.put(new JSONObject().put("id", flag.getFlag()).put("name", flag.getShow())
                    .put("netdisk", flag.isNetdisk() || netdisk).put("episodes", episodes));
        }
        return detailState(site.getKey(),video.getId(),VodConfig.getCid())
                .put("video",mapper.video(video,site.getKey())).put("sources",sources);
    }
    // Returning from the player must not call prepare() or request the site's details again.
    private JSONObject detailState(JSONObject params) throws Exception {
        int cid=NativeAppInput.currentConfig(params.opt("cid"),VodConfig.getCid());
        String site=NativeAppInput.text(params.opt("siteKey"),"siteKey",512);
        String id=NativeAppInput.text(params.opt("vodId"),"vodId",8192);
        return detailState(site,id,cid);
    }
    private JSONObject detailState(String site,String id,int cid) throws Exception {
        String key=key(site,id,cid);
        JSONObject state=new JSONObject().put("favorite",Keep.find(cid,key)!=null);
        History history=History.find(key);
        if(history==null||!history.canSave())return state;
        var episode=history.getEpisode();
        String line=history.getVodFlag();
        JSONObject progress=new JSONObject()
                .put("episodeId",episode.stableId(site,id,line))
                .put("positionMs",history.getPosition()).put("durationMs",history.getDuration());
        // Signed URLs may change between requests. Only plain labels are eligible for matching.
        if(!line.contains("://")&&episode.getName().matches("[\\p{L}\\p{N}\\p{Zs}._-]{1,80}")) {
            progress.put("sourceId",line).put("episodeName",episode.getName());
        }
        return state.put("progress",progress);
    }

    private static String key(String site,String id,int cid){return site+AppDatabase.SYMBOL+id+AppDatabase.SYMBOL+cid;}
    private JSONObject history() throws Exception {
        JSONArray items=new JSONArray();
        for(History item:History.get())items.put(mapper.video(item));
        return new JSONObject().put("items",items);
    }
    private JSONObject deleteHistory(JSONObject params) throws Exception {
        String key=NativeAppInput.text(params.opt("key"),"key",16384);
        int cid=NativeAppInput.integer(params.opt("cid"),"cid",0,Integer.MAX_VALUE);
        if(cid!=VodConfig.getCid())throw new IllegalArgumentException("历史记录配置已变化，请刷新");
        History target=History.get(cid).stream().filter(item->key.equals(item.getKey())).findFirst()
                .orElseThrow(()->new IllegalArgumentException("历史记录不存在"));
        target.delete();
        return history();
    }
    private JSONObject favorites() throws Exception {
        JSONArray items=new JSONArray();
        for(Keep item:Keep.getVod())if(item.getCid()==VodConfig.getCid())items.put(mapper.video(item));
        return new JSONObject().put("items",items);
    }
    private JSONObject favorite(JSONObject params) throws Exception {
        synchronized(CONFIG_LOCK) {
        if(params.has("cid")&&NativeAppInput.integer(params.opt("cid"),"cid",0,Integer.MAX_VALUE)!=VodConfig.getCid())
            throw new IllegalArgumentException("收藏配置已变化，请刷新");
        Site site=requireSite(params);
        String id=NativeAppInput.text(params.opt("vodId"),"vodId",8192);
        boolean selected=NativeAppInput.bool(params.opt("selected"),"selected");
        int cid=VodConfig.getCid();
        String key=key(site.getKey(),id,cid);
        Keep existing=Keep.find(cid,key);
        if(!selected){if(existing!=null)existing.delete();}
        else if(existing==null) {
            Vod video=loadVideo(params,site);
            Keep keep=new Keep();keep.setKey(key);keep.setCid(cid);keep.setType(0);keep.setSiteName(site.getName());
            keep.setVodName(video.getName());keep.setVodPic(video.getPic());keep.setCreateTime(System.currentTimeMillis());keep.save();
        }
        return new JSONObject().put("selected",selected);
        }
    }
    private JSONObject resourceStatus() throws Exception {
        return new JSONObject().put("running",ResourceUpdates.isRunning()).put("lastUpdated",ResourceUpdates.lastUpdated())
                .put("lastResult",ResourceUpdates.lastResult()).put("intervalDays",ResourceUpdates.intervalDays()).put("autoEnabled",ResourceUpdates.autoEnabled());
    }
    @Override public void close(){closed=true;subscriptions.close();authorization.close();search.close();mapper.clear();backups.close();live.close();}
}
