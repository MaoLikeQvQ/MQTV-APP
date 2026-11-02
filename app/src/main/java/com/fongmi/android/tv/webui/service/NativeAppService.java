package com.fongmi.android.tv.webui.service;

import android.app.Activity;
import android.net.Uri;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.MobileHomeFeed;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.impl.Callback;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

/** Background-only application operations shared by all React device layouts. */
public final class NativeAppService implements AutoCloseable {
    public record ImageRequest(String url, Map<String,String> headers) {}
    private static final Object CONFIG_LOCK=new Object();
    private static volatile boolean restoring;
    private final NativeAuthorizationService authorization=new NativeAuthorizationService();
    private final NativeVideoMapper mapper=new NativeVideoMapper();
    private final NativeSearchService search;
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
    /** Native-only file picker result; never exposed as a bridge action accepting file paths. */
    public JSONObject importLive(Uri uri) throws Exception {
        synchronized(CONFIG_LOCK){requireAvailable();return live.importFile(uri);}
    }
    public String originalPicture(String proxy) {return closed?"":mapper.originalPicture(proxy);}
    public com.fongmi.android.tv.bean.Channel liveChannel(String token) {
        synchronized(CONFIG_LOCK){requireAvailable();return live.channel(token);}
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
        if("search.terms".equals(action)){requireAvailable();return searchTerms(params);}
        if("search.history".equals(action)){requireAvailable();return new JSONObject().put("items",com.fongmi.android.tv.search.RecentSearches.list());}
        if("search.history.clear".equals(action)){requireAvailable();return new JSONObject().put("items",com.fongmi.android.tv.search.RecentSearches.clear());}
        if("search.start".equals(action)){
            requireAvailable();
            String keyword=NativeAppInput.text(params.opt("keyword"),"keyword",128).trim();
            com.fongmi.android.tv.search.RecentSearches.add(keyword);
            return search.start(params,this::prepare);
        }
        if("search.snapshot".equals(action)){requireAvailable();return search.snapshot(params);}
        if("search.cancel".equals(action)){requireAvailable();return search.cancel(params);}
        if("settings.get".equals(action)){requireAvailable();return NativeSettingsService.get();}
        if("settings.set".equals(action)){requireAvailable();return NativeSettingsService.set(params);}
        if("settings.mpv.get".equals(action)){requireAvailable();return NativeSettingsService.mpvGet();}
        if("settings.mpv.set".equals(action)){requireAvailable();return NativeSettingsService.mpvSet(params);}
        if("resources.status".equals(action)){requireAvailable();return resourceStatus();}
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
            case "backup.create" -> backups.create();
            case "backup.restore" -> restore(params);
            case "live.groups" -> live.groups();
            case "live.channels" -> live.channels(params);
            case "live.unlock" -> live.unlock(params);
            case "live.configure" -> live.configure(params);
            case "home.load" -> home(params);
            case "detail.load" -> detail(params);
            case "history.list" -> history();
            case "history.delete" -> deleteHistory(params);
            case "favorites.list" -> favorites();
            case "favorites.set" -> favorite(params);
            case "resources.update" -> {ResourceUpdates.refresh();yield resourceStatus();}
            case "config.set" -> configure(params);
            case "sites.select" -> selectSite(params);
            default -> throw new IllegalArgumentException("Unsupported application action: "+action);
        };
    }
    private JSONObject restore(JSONObject params) throws Exception {
        return backups.restore(params,()->{restoring=true;search.reset();},restored->{
            try {
                if(restored) {
                    search.reset();live.close();mapper.clear();
                    VodConfig.get().clear().init();
                    com.fongmi.android.tv.api.config.LiveConfig.get().clear().init();
                    SearchSources.invalidateRuntime();MobileHomeFeed.invalidateRuntime();
                }
            } finally {restoring=false;}
        });
    }
    private JSONObject bootstrap() throws Exception {
        boolean ready=true;
        try { prepare(); } catch(Exception error) {
            if(error instanceof InterruptedException)throw error;
            ready=false;android.util.Log.w("NativeAppService","Resource initialization failed",error);
        }
        return new JSONObject().put("ready",ready).put("error",ready?"":"资源初始化失败，可更新资源、修改配置后重试")
                .put("version",BuildConfig.VERSION_NAME).put("versionCode",BuildConfig.VERSION_CODE)
                .put("channels",channels()).put("config",configuration()).put("settings",NativeSettingsService.get());
    }
    private JSONArray channels() throws Exception {
        JSONArray result=new JSONArray();
        for(var channel:MobileHomeFeed.tabs())result.put(new JSONObject().put("id",channel.getTypeId().substring(MobileHomeFeed.PREFIX.length())).put("name",channel.getTypeName()));
        return result;
    }
    private void prepare() throws Exception {
        synchronized(CONFIG_LOCK) {
            requireAvailable();
            // Seed only an empty installation; preserve manually selected subscriptions and config IDs.
            Config current=Config.vod();
            if(current.isEmpty())current=Config.find(ResourceUpdates.URL,"资源池",0);
            if(VodConfig.get().getSites().isEmpty())load(current);
            ResourceUpdates.ensureAvailable();
            Config pool=Config.find(ResourceUpdates.URL,"聚合搜索资源",0);
            if(pool.getJson()!=null&&!pool.getJson().isEmpty())SearchSources.register(pool.getUrl(),pool.getJson(),false);
        }
    }
    private void load(Config config) throws Exception {
        CountDownLatch done=new CountDownLatch(1);
        AtomicReference<String> failure=new AtomicReference<>();
        VodConfig.load(config,new Callback(){
            @Override public void success(){done.countDown();}
            @Override public void error(String message){failure.set(message==null||message.isBlank()?"资源配置加载失败":message);done.countDown();}
        });
        if(!done.await(45,TimeUnit.SECONDS))throw new java.io.IOException("资源配置加载超时，请重试");
        if(failure.get()!=null)throw new java.io.IOException(failure.get());
    }
    private JSONObject configuration() throws Exception {
        Config config=VodConfig.get().getConfig();
        JSONArray sites=new JSONArray();
        for(Site site:VodConfig.get().getSites())sites.put(new JSONObject().put("key",site.getKey()).put("name",site.getName()));
        // A subscription URL can contain credentials. Editing accepts a new URL but bootstrap does not reveal it.
        return new JSONObject().put("id",config.getId()).put("name",config.getName()).put("configured",!config.isEmpty())
                .put("currentHomeKey",VodConfig.get().getHome().getKey()).put("sites",sites);
    }
    private JSONObject configure(JSONObject params) throws Exception {
        String url=NativeAppInput.text(params.opt("url"),"url",4096).trim();
        Uri parsed=Uri.parse(url);
        if(!("https".equals(parsed.getScheme())||"http".equals(parsed.getScheme()))||parsed.getHost()==null)
            throw new IllegalArgumentException("配置地址必须是 HTTP 或 HTTPS URL");
        synchronized(CONFIG_LOCK) {
            Config previous=VodConfig.get().getConfig();
            try{load(Config.find(url,"自定义配置",0));}
            catch(Exception error){
                if(!previous.isEmpty())try{load(previous);}catch(Exception restore){error.addSuppressed(restore);}
                throw error;
            }
            return configuration();
        }
    }
    private JSONObject selectSite(JSONObject params) throws Exception {
        prepare();
        String key=NativeAppInput.text(params.opt("siteKey"),"siteKey",512);
        Site site=VodConfig.get().getSites().stream().filter(item->item.getKey().equals(key)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("站点不在当前配置中"));
        VodConfig.get().setHome(site);
        return configuration();
    }
    private JSONObject home(JSONObject params) throws Exception {
        prepare();
        String channel=NativeAppInput.text(params.opt("channel"),"channel",128);
        if(!channel.startsWith(MobileHomeFeed.PREFIX))channel=MobileHomeFeed.PREFIX+channel;
        final String selected=channel;
        if(MobileHomeFeed.tabs().stream().noneMatch(item->item.getTypeId().equals(selected)))throw new IllegalArgumentException("Unknown channel");
        int page=params.has("page")?NativeAppInput.integer(params.opt("page"),"page",1,10000):1;
        boolean refresh=params.has("refresh")&&NativeAppInput.bool(params.opt("refresh"),"refresh");
        synchronized(CONFIG_LOCK) {
            if(!MobileHomeFeed.initialized())MobileHomeFeed.initialize((done,total,name)->{
                try{events.accept("home.initialization",new JSONObject().put("completed",done).put("total",total).put("name",name));}
                catch(Exception error){throw new IllegalStateException(error);}
            });
        }
        Result result=MobileHomeFeed.page(channel,Integer.toString(page),refresh);
        JSONArray items=new JSONArray();
        for(Vod vod:result.getList())items.put(mapper.video(vod,VodConfig.get().getHome().getKey()));
        return new JSONObject().put("items",items).put("channels",channels()).put("page",page).put("pageCount",result.getPageCount()).put("message",result.getMsg());
    }
    private Site requireSite(JSONObject params) throws Exception {
        prepare();
        String key=NativeAppInput.text(params.opt("siteKey"),"siteKey",512);
        if(params.has("cid"))NativeAppInput.currentConfig(params.opt("cid"),VodConfig.getCid());
        Site site=VodConfig.get().getSite(key);
        if(site.isEmpty())throw new IllegalArgumentException("站点不存在或资源已更新，请重新搜索");
        return site;
    }
    private Vod loadVideo(JSONObject params,Site site) throws Exception {
        String id=NativeAppInput.text(params.opt("vodId"),"vodId",8192);
        Result result=SiteApi.detailContent(site.getKey(),id);
        Vod video=result.getList().stream().filter(item->id.equals(item.getId())).findFirst()
                .orElseThrow(()->new IllegalStateException("影片详情不可用"));
        video.setSite(site);
        return video;
    }
    private JSONObject detail(JSONObject params) throws Exception {
        synchronized(CONFIG_LOCK) {
        Site site=requireSite(params);
        Vod video=loadVideo(params,site);
        JSONArray sources=new JSONArray();
        for(Flag flag:video.getFlags()) {
            JSONArray episodes=new JSONArray();
            for(var episode:flag.getEpisodes())episodes.put(new JSONObject().put("id",episode.getUrl()).put("name",episode.getName()));
            sources.put(new JSONObject().put("id",flag.getFlag()).put("name",flag.getShow()).put("netdisk",flag.isNetdisk() || com.fongmi.android.tv.api.policy.SourcePolicy.netdiskSource(site.getName(), site.getKey(), site.getApi())).put("episodes",episodes));
        }
        return new JSONObject().put("video",mapper.video(video,site.getKey())).put("sources",sources)
                .put("favorite",Keep.find(key(site.getKey(),video.getId(),VodConfig.getCid()))!=null);
        }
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
    @Override public void close(){closed=true;authorization.close();search.close();mapper.clear();backups.close();live.close();}
}
