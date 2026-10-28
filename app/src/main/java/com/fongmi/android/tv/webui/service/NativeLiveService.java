package com.fongmi.android.tv.webui.service;

import android.net.Uri;
import com.fongmi.android.tv.api.LiveApi;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.impl.Callback;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Live catalog DTOs omit stream URLs and group passwords, retaining native protection. */
final class NativeLiveService {
    private final Map<String,Group> groups=new HashMap<>();
    private final Map<String,Channel> channels=new HashMap<>();
    private final Map<Channel,String> channelIds=new HashMap<>();
    private final Set<Group> unlocked=new HashSet<>();
    private Live current;
    synchronized JSONObject groups() throws Exception {
        load();
        JSONArray items=new JSONArray();
        groups.clear();
        for(Group group:current.getGroups()) {
            String token=UUID.randomUUID().toString();groups.put(token,group);
            items.put(new JSONObject().put("id",token).put("name",group.getName()).put("locked",group.isHidden()&&!unlocked.contains(group)).put("count",group.getChannel().size()));
        }
        return new JSONObject().put("name",current.getName()).put("items",items);
    }
    synchronized JSONObject channels(JSONObject params) throws Exception {
        load();
        Group group=requireGroup(params);
        if(group.isHidden()&&!unlocked.contains(group))throw new IllegalStateException("该分组需要密码");
        JSONArray items=new JSONArray();
        for(Channel channel:group.getChannel()) {
            channel.setGroup(group);
            String token=channelIds.computeIfAbsent(channel,ignored->UUID.randomUUID().toString());channels.put(token,channel);
            items.put(new JSONObject().put("id",token).put("name",channel.getName()).put("number",channel.getNumber()).put("lineCount",channel.getUrls().size()));
        }
        return new JSONObject().put("groupId",params.getString("groupId")).put("items",items);
    }
    synchronized JSONObject unlock(JSONObject params) throws Exception {
        Group group=requireGroup(params);
        if(!group.getPass().equals(NativeAppInput.text(params.opt("password"),"password",128)))throw new IllegalArgumentException("分组密码错误");
        unlocked.add(group);return channels(params);
    }
    private Group requireGroup(JSONObject params) {
        String id=NativeAppInput.text(params.opt("groupId"),"groupId",128);
        Group group=groups.get(id);
        if(group==null)throw new IllegalArgumentException("直播分组已变化，请刷新");
        return group;
    }
    synchronized Channel channel(String token) {
        // A previously issued token cannot outlive its live configuration or protection state.
        if(current==null||current!=LiveConfig.get().getHome()){close();return null;}
        Channel channel=channels.get(token);
        if(channel==null||channel.getGroup()==null)return null;
        Group group=channel.getGroup();
        return current.getGroups().contains(group)&&(!group.isHidden()||unlocked.contains(group))?channel:null;
    }
    private void load() throws Exception {
        if(LiveConfig.get().getLives().isEmpty()) {
            Config config=Config.live();
            if(config.isEmpty())throw new IllegalStateException("尚未配置直播资源，请先添加直播配置");
            loadConfig(config);
        }
        Live selected=LiveConfig.get().getHome();
        if(current!=selected){close();current=selected;}
        if(current.getGroups().isEmpty())LiveApi.parse(current);
        if(current.getGroups().isEmpty())throw new IllegalStateException("直播资源没有可用频道");
    }
    synchronized JSONObject configure(JSONObject params) throws Exception {
        String url=NativeAppInput.text(params.opt("url"),"url",4096).trim();Uri parsed=Uri.parse(url);
        if(!("https".equals(parsed.getScheme())||"http".equals(parsed.getScheme()))||parsed.getHost()==null)throw new IllegalArgumentException("配置地址必须是 HTTP 或 HTTPS URL");
        return configureUrl(url);
    }
    synchronized JSONObject importFile(Uri uri) throws Exception {
        if(uri==null||!"file".equalsIgnoreCase(uri.getScheme()))throw new IllegalArgumentException("直播文件尚未完成本地导入");
        return configureUrl(com.fongmi.android.tv.utils.UrlUtil.toLocalUrl(uri));
    }
    private JSONObject configureUrl(String url) throws Exception {
        Config previous=LiveConfig.get().getConfig();
        try{loadConfig(Config.find(url,"自定义直播",1));}
        catch(Exception error){if(!previous.isEmpty())try{loadConfig(previous);}catch(Exception restore){error.addSuppressed(restore);}throw error;}
        close();return groups();
    }
    private void loadConfig(Config config) throws Exception {
        CountDownLatch done=new CountDownLatch(1);AtomicReference<String> failure=new AtomicReference<>();
        LiveConfig.load(config,new Callback(){@Override public void success(){done.countDown();}@Override public void error(String error){failure.set(error==null||error.isBlank()?"直播配置加载失败":error);done.countDown();}});
        if(!done.await(45,TimeUnit.SECONDS))throw new java.io.IOException("直播资源加载超时");
        if(failure.get()!=null)throw new java.io.IOException(failure.get());
    }
    synchronized void close(){current=null;groups.clear();channels.clear();channelIds.clear();unlocked.clear();}
}
