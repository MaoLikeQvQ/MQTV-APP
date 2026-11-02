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
  service.close();System.out.println("NativeSearchServiceTest passed: ordering, stale cancellation, stale events");
 }
 static JSONObject params(String keyword)throws Exception{return new JSONObject().put("keyword",keyword);}
 static JSONObject id(JSONObject state)throws Exception{return new JSONObject().put("sessionId",state.getString("sessionId"));}
 interface Action{void run()throws Exception;}
 static void reject(Action action)throws Exception{try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("stale operation accepted");}
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
