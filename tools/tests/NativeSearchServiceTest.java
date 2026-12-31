package com.fongmi.android.tv.webui.service;
import com.fongmi.android.tv.bean.*;
import com.fongmi.android.tv.search.AllSourcesSearch;
import org.json.JSONObject;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public final class NativeSearchServiceTest {
 public static void main(String[]args)throws Exception{
  AtomicInteger events=new AtomicInteger();
  NativeSearchService service=new NativeSearchService(new NativeVideoMapper(),(name,state)->events.incrementAndGet());
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  AtomicReference<Throwable> oldResult=new AtomicReference<>();
  Thread old=new Thread(()->{try{service.start(params("old"),()->{entered.countDown();if(!release.await(2,TimeUnit.SECONDS))throw new AssertionError("timeout");});}catch(Throwable error){oldResult.set(error);}});
  old.start();check(entered.await(2,TimeUnit.SECONDS),"old request entered preparation");
  JSONObject current=service.start(params("new"),()->{});
  AllSourcesSearch transport=AllSourcesSearch.latest;
  release.countDown();old.join(2000);check(!old.isAlive(),"old request completed");
  check(oldResult.get() instanceof IllegalArgumentException,"slow old start is rejected");
  check("new".equals(service.snapshot(id(current)).getString("keyword")),"new request remains current");
  check(!transport.closed,"old start cannot cancel new transport");
  String stale=current.getString("sessionId");
  JSONObject newer=service.start(params("newer"),()->{});
  AllSourcesSearch newerTransport=AllSourcesSearch.latest;
  check(transport.closed,"replacement closes old transport");
  reject(()->service.cancel(new JSONObject().put("sessionId",stale)));
  check(!newerTransport.closed,"stale cancel cannot close new transport");
  int before=events.get();transport.listener.onResult(new Site(),new Result());transport.listener.onProgress(1,1,0,false);
  check(events.get()==before,"old callbacks suppressed");
  service.cancel(id(newer));check(newerTransport.closed,"current cancel closes transport");
  newerTransport.listener.onProgress(1,1,0,false);check(events.get()==before,"cancelled callbacks suppressed");
  JSONObject beforeReset=service.start(params("before reset"),()->{});
  AllSourcesSearch resetTransport=AllSourcesSearch.latest;
  service.reset();check(resetTransport.closed,"restore reset closes transport");
  reject(()->service.snapshot(id(beforeReset)));
  JSONObject afterReset=service.start(params("after reset"),()->{});
  check("after reset".equals(service.snapshot(id(afterReset)).getString("keyword")),"reset permits a new search");
  AllSourcesSearch grouped = AllSourcesSearch.latest;
  grouped.listener.onResult(new Site(), new Result(new Vod("normal", "凡人修仙传", false), new Vod("drama", "凡人修仙传(剧版)", false)));
  grouped.listener.onResult(new Site(), new Result(new Vod("cloud", "凡人修仙传", true), new Vod("normal", "凡人修仙传", false)));
  var cards = service.snapshot(id(afterReset)).getJSONArray("items");
  check(cards.length() == 2, "same title grouped, drama separate");
  var card = cards.getJSONObject(0);
  check(card.getInt("sourceCount") == 2, "all distinct source identities retained");
  check(card.getString("vodId").equals("cloud"), "netdisk representative opens first");
  check(card.getJSONArray("searchSources").getJSONObject(1).getString("vodId").equals("normal"), "ordinary source retained for switching");
  String stableId = card.getString("id");
  grouped.listener.onResult(new Site(), new Result(new Vod("third", "凡人修仙传", true)));
  check(service.snapshot(id(afterReset)).getJSONArray("items").getJSONObject(0).getString("id").equals(stableId), "group identity stable as sources arrive");
  NativeVideoMapper.authorized=false;
  var hidden=service.snapshot(id(afterReset)).getJSONArray("items").getJSONObject(0);
  check(hidden.getInt("sourceCount")==1 && hidden.getString("vodId").equals("normal"),"authorization removal hides cached netdisk choices and selects ordinary representative");
  NativeVideoMapper.authorized=true;
  int beforeAuthorization=events.get();
  service.authorizationChanged();
  check(events.get()==beforeAuthorization+1,"authorization publishes existing search results");
  check(service.snapshot(id(afterReset)).getJSONArray("items").getJSONObject(0).getInt("sourceCount")==3,"authorization success restores existing search choices without another search");
  var similar=service.start(params("背着善哉跑"),()->{});
  var listener=AllSourcesSearch.latest.listener;
  listener.onResult(new Site(),new Result(new Vod("variant","背着善宰跑普通话版",false)));
  check(service.snapshot(id(similar)).getJSONArray("items").getJSONObject(0).getBoolean("similar"),"mark similar titles");
  listener.onResult(new Site(),new Result(new Vod("exact","背着善哉跑",false)));
  var finalItems=service.snapshot(id(similar)).getJSONArray("items");
  check(finalItems.length()==1 && finalItems.getJSONObject(0).getString("vodId").equals("exact"),"prefer late exact result");
  var oldTransport = AllSourcesSearch.latest;
  AllSourcesSearch.saved = java.util.Map.of(new Site(), new Result(
          new Vod("middle", "小龙餐馆", false), new Vod("prefix", "龙餐馆番外", false),
          new Vod("first", "龙餐馆续集", false), new Vod("second", "龙餐馆续集", false),
          new Vod("normal", "龙餐馆", false), new Vod("cloud", "龙餐馆", true)));
  var hit = service.start(params("龙餐馆"), ()->{});
  check(hit.getBoolean("completed") && hit.getJSONObject("progress").getInt("finished")==1, "cache response is complete");
  check(hit.getJSONArray("items").getJSONObject(0).getInt("sourceCount")==2, "group cached choices");
  var ranked = hit.getJSONArray("items");
  check(ranked.getJSONObject(0).getString("title").equals("龙餐馆")
          && ranked.getJSONObject(1).getString("title").equals("龙餐馆续集")
          && ranked.getJSONObject(2).getString("title").equals("龙餐馆番外")
          && ranked.getJSONObject(3).getString("title").equals("小龙餐馆"), "title relevance before source count");
  check(oldTransport.closed && AllSourcesSearch.latest==oldTransport, "partial disk hit starts no background search");
  NativeVideoMapper.authorized=false;
  var limited=service.start(params("龙餐馆"),()->{});
  check(limited.getJSONArray("items").getJSONObject(0).getInt("sourceCount")==1, "cache hit must respect current account");
  check(AllSourcesSearch.latest==oldTransport, "visible ordinary result is sufficient");
  int reads=AllSourcesSearch.cacheReads;
  service.start(params("龙餐馆").put("refresh",true),()->{});
  var manual=AllSourcesSearch.latest;
  check(reads==AllSourcesSearch.cacheReads && manual!=oldTransport && manual.refresh,"manual refresh bypasses disk");
  AllSourcesSearch.saved=java.util.Map.of(new Site(),new Result(new Vod("cloud","龙餐馆",true)));
  var unavailable=service.start(params("龙餐馆"),()->{});
  check(!unavailable.getBoolean("completed") && AllSourcesSearch.latest!=manual && AllSourcesSearch.latest.refresh,"no visible cached result starts fresh lookup");
  AllSourcesSearch.saved=java.util.Map.of(new Site(),new Result(new Vod[]{}));
  var empty=service.start(params("龙餐馆"),()->{});
  check(!empty.getBoolean("completed") && AllSourcesSearch.latest.refresh,"empty cached results start fresh lookup");
  service.close();System.out.println("NativeSearchServiceTest passed: ordering, stale cancellation, stale events");
 }
 static JSONObject params(String keyword)throws Exception{return new JSONObject().put("keyword",keyword);}
 static JSONObject id(JSONObject state)throws Exception{return new JSONObject().put("sessionId",state.getString("sessionId"));}
 interface Action{void run()throws Exception;}
 static void reject(Action action)throws Exception{try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("stale operation accepted");}
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
