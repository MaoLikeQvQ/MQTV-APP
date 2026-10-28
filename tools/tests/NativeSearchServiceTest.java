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
  service.close();System.out.println("NativeSearchServiceTest passed: ordering, stale cancellation, stale events");
 }
 static JSONObject params(String keyword)throws Exception{return new JSONObject().put("keyword",keyword);}
 static JSONObject id(JSONObject state)throws Exception{return new JSONObject().put("sessionId",state.getString("sessionId"));}
 interface Action{void run()throws Exception;}
 static void reject(Action action)throws Exception{try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("stale operation accepted");}
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
