package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.search.AllSourcesSearch;
import com.fongmi.android.tv.search.SearchSession;
import com.fongmi.android.tv.search.TitleGroups;
import com.github.catvod.utils.Trans;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.BiConsumer;

final class NativeSearchService implements AutoCloseable {
    private final NativeVideoMapper mapper;
    private final BiConsumer<String,JSONObject> events;
    private final LinkedHashMap<String,JSONObject> items=new LinkedHashMap<>();
    private AllSourcesSearch search;
    private String sessionId="",keyword="";
    private int finished,total,failed;
    private long revision;
    private boolean discovering,closed,active;
    NativeSearchService(NativeVideoMapper mapper,BiConsumer<String,JSONObject> events) { this.mapper=mapper;this.events=events; }
    interface Initializer { void run() throws Exception; }
    JSONObject start(JSONObject params, Initializer initialize) throws Exception {
        String nextKeyword=NativeAppInput.text(params.opt("keyword"),"keyword",128).trim();
        boolean refresh=params.has("refresh")&&NativeAppInput.bool(params.opt("refresh"),"refresh");
        final String id=UUID.randomUUID().toString();
        AllSourcesSearch previous;
        synchronized(this) {
            if(closed) throw new IllegalStateException("Search service closed");
            previous=search;search=null;
            active=true;sessionId=id;keyword=nextKeyword;items.clear();finished=total=failed=0;discovering=true;revision++;
        }
        // Reserve identity before resource initialization: a slower older start may never replace a newer one.
        if(previous!=null)previous.close();
        try { initialize.run(); }
        catch(Exception error) {
            synchronized(this) { if(id.equals(sessionId)){active=false;discovering=false;revision++;} }
            throw error;
        }
        synchronized(this) {
            if(closed||!active||!id.equals(sessionId))throw new IllegalArgumentException("Search session is stale");
        }
        if (!refresh) {
            // Rebuild cards from local source data. Poster tokens and authorizations are session-specific.
            var cached = AllSourcesSearch.cached(nextKeyword);
            synchronized (this) {
                if (closed || !active || !id.equals(sessionId)) throw new IllegalArgumentException("Search session is stale");
                for (var entry : cached.entrySet()) addItems(entry.getKey(), entry.getValue());
                if (items.values().stream().anyMatch(mapper::searchVisible)) {
                    finished = total = cached.size();
                    discovering = false;
                    revision++;
                    return snapshotLocked();
                }
                items.clear();
            }
        }
        // No usable visible result: bypass empty or filtered per-site entries as well.
        AllSourcesSearch next=new AllSourcesSearch(nextKeyword,true,true,new SearchSession.Listener<>() {
            @Override public void onResult(Site site,Result result) {
                synchronized(NativeSearchService.this) {
                    if(closed||!active||!id.equals(sessionId)) return;
                    addItems(site, result);
                    revision++;
                }
            }
            @Override public void onProgress(int done,int count,int errors,boolean pending) {
                JSONObject state;
                synchronized(NativeSearchService.this) {
                    if(closed||!active||!id.equals(sessionId)) return;
                    finished=done;total=count;failed=errors;discovering=pending;revision++;
                    try { state=snapshotLocked(); } catch(Exception error) { throw new IllegalStateException(error); }
                }
                events.accept("search.changed",state);
            }
        });
        synchronized(this) {
            if(!closed&&active&&id.equals(sessionId)) {search=next;return snapshotLocked();}
        }
        next.close();
        throw new IllegalArgumentException("Search session is stale");
    }
    private void addItems(Site site, Result result) {
        for (Vod vod : result.getList()) {
            try {
                JSONObject video = mapper.video(vod, site.getKey());
                if (TitleGroups.nearTitle(Trans.t2s(video.optString("title")), Trans.t2s(keyword)))
                    video.put("similar", true);
                items.put(video.getString("id"), video);
            } catch (Exception error) {
                android.util.Log.w("NativeSearch", "Cannot map search result", error);
            }
        }
    }
    synchronized JSONObject snapshot(JSONObject params) throws Exception { require(params);return snapshotLocked(); }
    /** 授权成功后重新发布已有结果，让隐藏的来源无需重复搜索即可出现。 */
    void authorizationChanged() throws Exception {
        JSONObject state;
        synchronized(this) {
            if(closed || sessionId.isEmpty()) return;
            revision++;
            state=snapshotLocked();
        }
        events.accept("search.changed",state);
    }
    JSONObject cancel(JSONObject params) throws Exception {
        AllSourcesSearch current;
        JSONObject state;
        synchronized(this) {
            require(params);
            current=search;search=null;active=false;discovering=false;finished=total;revision++;
            state=snapshotLocked();
        }
        // Never close while holding this monitor: callbacks hold SearchSession's monitor first.
        if(current!=null)current.close();
        return state;
    }
    private void require(JSONObject params) {
        if(!sessionId.equals(NativeAppInput.text(params.opt("sessionId"),"sessionId",128))) throw new IllegalArgumentException("Search session is stale");
    }
    private JSONObject snapshotLocked() throws Exception {
        return new JSONObject().put("sessionId",sessionId).put("keyword",keyword).put("revision",revision)
                .put("items",groupedItems()).put("completed",!discovering&&finished>=total)
                .put("progress",new JSONObject().put("finished",finished).put("total",total).put("failed",failed).put("discovering",discovering));
    }
    private JSONArray groupedItems() throws Exception {
        var groups = new TitleGroups<JSONObject>(
                item -> Trans.t2s(item.optString("title")),
                item -> item.optString("id"));
        var visible = items.values().stream().filter(mapper::searchVisible).toList();
        var exact = visible.stream().filter(item -> !item.optBoolean("similar")).toList();
        groups.addAll(exact.isEmpty() ? visible : exact);
        JSONArray result = new JSONArray();
        String query = TitleGroups.titleKey(Trans.t2s(keyword));
        var ranked = groups.snapshot();
        // Keep ties in arrival order. More sources must never push a full title below a partial match.
        ranked.sort(Comparator.<TitleGroups.Group<JSONObject>>comparingInt(group ->
                group.key().equals(query) ? 0 : group.key().startsWith(query) ? 1 : 2)
                .thenComparingInt(group -> -group.sources().size()));
        for (var group : ranked) {
            var choices = new java.util.ArrayList<>(group.sources());
            choices.sort(java.util.Comparator.comparing(item -> !item.optBoolean("netdisk")));
            JSONObject representative = new JSONObject(choices.get(0).toString());
            representative.put("id", "title:" + group.key());
            representative.put("searchSources", new JSONArray(choices));
            representative.put("sourceCount", choices.size());
            result.put(representative);
        }
        return result;
    }
    private void cancelCurrent() {
        AllSourcesSearch current;
        synchronized(this) { current=search;search=null;active=false; }
        if(current!=null) current.close();
    }
    void reset() {
        AllSourcesSearch current;
        synchronized(this) {
            current=search;search=null;active=false;sessionId="";keyword="";items.clear();
            discovering=false;finished=total=failed=0;revision++;
        }
        if(current!=null)current.close();
    }
    @Override public void close() { synchronized(this){closed=true;}cancelCurrent(); }
}
