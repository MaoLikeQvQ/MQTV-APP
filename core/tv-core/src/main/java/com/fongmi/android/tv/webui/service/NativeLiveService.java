package com.fongmi.android.tv.webui.service;

import android.net.Uri;
import com.fongmi.android.tv.api.LiveApi;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.tv.core.SubscriptionAddress;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Live catalog DTOs omit stream URLs and group passwords, retaining native protection. */
final class NativeLiveService {
    private final Map<String,Group> groups=new HashMap<>();
    private final Map<String,Channel> channels=new HashMap<>();
    private final Map<Channel,String> channelIds=new IdentityHashMap<>();
    private final Set<Group> unlocked=Collections.newSetFromMap(new IdentityHashMap<>());
    private Live current;
    synchronized JSONObject groups() throws Exception {
        JSONArray items=new JSONArray();
        if (!load()) return new JSONObject().put("name", "").put("items", items);
        groups.clear();
        channels.clear();
        channelIds.clear();
        for(Group group:current.getGroups()) {
            if (group.isEmpty()) continue;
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
        if (group == null || current != LiveConfig.get().getHome()
                || current.getGroups().stream().noneMatch(item -> item == group)) {
            throw new IllegalArgumentException("直播分组已变化，请刷新");
        }
        return group;
    }
    synchronized Channel channel(String token) {
        // A previously issued token cannot outlive its live configuration or protection state.
        if(current==null||current!=LiveConfig.get().getHome()){close();return null;}
        Channel channel=channels.get(token);
        if(channel==null||channel.getGroup()==null)return null;
        Group group=channel.getGroup();
        if (group.isHidden() && !unlocked.contains(group)) return null;
        if (current.getGroups().stream().noneMatch(item -> item == group)) return null;
        return group.getChannel().stream().anyMatch(item -> item == channel) ? channel : null;
    }
    private boolean load() throws Exception {
        Config config = LiveConfig.selected();
        if (config.isEmpty()) {
            close();
            return false;
        }
        LiveConfig live = LiveConfig.get();
        if (live.getLives().isEmpty() || !config.equals(live.getConfig())) LiveConfig.select(config.getUrl());
        Live selected = LiveConfig.get().getHome();
        if (current != selected) {
            close();
            // Normalize the optional favorites group before computing native channel indices.
            if (selected.getGroups().isEmpty() || !selected.getGroups().get(0).isKeep()) LiveApi.parse(selected);
            if (selected.getGroups().isEmpty()) throw new IllegalStateException("直播资源没有可用频道");
            current = selected;
        }
        return true;
    }
    synchronized JSONObject configure(JSONObject params) throws Exception {
        return configureUrl(SubscriptionAddress.validate(NativeAppInput.text(params.opt("url"), "url", 4096)));
    }
    synchronized JSONObject importFile(Uri uri) throws Exception {
        if(uri==null||!"file".equalsIgnoreCase(uri.getScheme()))throw new IllegalArgumentException("直播文件尚未完成本地导入");
        return configureUrl(com.fongmi.android.tv.utils.UrlUtil.toLocalUrl(uri));
    }
    private JSONObject configureUrl(String url) throws Exception {
        LiveConfig.select(url);
        close();
        return groups();
    }
    synchronized void close(){current=null;groups.clear();channels.clear();channelIds.clear();unlocked.clear();}
}
