package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;
import com.fongmi.android.tv.api.Decoder;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.search.AllSourcesSearch;
import com.fongmi.android.tv.search.MobileSearchTask;
import com.fongmi.android.tv.search.SearchSession;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.Files;
import java.lang.reflect.Field;

public class AllSearchProbe extends Instrumentation {
 private Bundle args; private final Bundle report=new Bundle();
 @Override public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
 private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 private static final String BASE="http://127.0.0.1:18746";
 private void loadHome() throws Exception {
  CountDownLatch loaded=new CountDownLatch(1);String[] error={null};
  runOnMainSync(()->VodConfig.load(Config.find(BASE+"/home","home",0),new Callback(){@Override public void success(){loaded.countDown();}@Override public void error(String e){error[0]=e;loaded.countDown();}}));
  require(loaded.await(20,TimeUnit.SECONDS)&&error[0]==null,"home load: "+error[0]);
 }
 private void fixture() throws Exception {
  loadHome();
  String homeKey=VodConfig.get().getHome().getKey();int cid=VodConfig.getCid();
  require(SearchSources.initialSites().stream().filter(Site::isSearchable).count()>800,"bundled pool missing");
  require(VodConfig.get().getSites().size()==1&&VodConfig.get().getHome().getKey().equals(homeKey),"pool changed homepage");
  report.putBoolean("bundledPoolIncluded",true);
  for(String name:List.of("contexts","subscriptions")){Field f=SearchSources.class.getDeclaredField(name);f.setAccessible(true);((Map<?,?>)f.get(null)).clear();}
  for(String path:List.of("/home","/pool")) {
   String json=Decoder.getJson(BASE+path,"fixture"); SearchSources.register(BASE+path,json,false);
   Config config=Config.find(BASE+path,path,0);config.setJson(json);config.save();
  }
  Config.find(BASE+"/warehouse","warehouse",0);
  Set<String> apis=ConcurrentHashMap.newKeySet();Set<String> keys=ConcurrentHashMap.newKeySet();
  CountDownLatch done=new CountDownLatch(1);int[] totals=new int[3];AllSourcesSearch[] search={null};
  runOnMainSync(()->search[0]=new AllSourcesSearch("龙餐馆",new SearchSession.Listener<>(){
   @Override public void onResult(Site site,Result result){require(!result.getList().isEmpty(),"empty fixture result");apis.add(site.getApi());keys.add(site.getKey());require(!VodConfig.get().getSite(site.getKey()).isEmpty(),"site not registered");}
   @Override public void onProgress(int finished,int total,int failed,boolean discovering){if(!discovering&&finished==total){totals[0]=finished;totals[1]=total;totals[2]=failed;done.countDown();}}
  }));
  require(done.await(40,TimeUnit.SECONDS),"search incomplete");runOnMainSync(()->search[0].close());
  require(totals[1]==103&&totals[2]==0,"expected 103 distinct searchable nodes: "+Arrays.toString(totals));
  require(apis.size()==103&&keys.size()==103,"not all node identities participated");
  require(!apis.contains(BASE+"/cms/disabled"),"disabled source searched");
  Site extra=keys.stream().map(key->VodConfig.get().getSite(key)).filter(site->site.getApi().endsWith("/extra")).findFirst().orElseThrow();
  Site home=keys.stream().map(key->VodConfig.get().getSite(key)).filter(site->site.getApi().endsWith("/home")).findFirst().orElseThrow();
  require(!extra.getKey().equals(home.getKey()),"cross-subscription same key collision");
  require(SearchSources.context(extra.getKey()).getFlags().contains("extraflag"),"wrong source flags");
  require(!SiteApi.detailContent(extra.getKey(),"hit").getVod().getFlags().isEmpty(),"external detail episodes unavailable");
  require(!SiteApi.playerContent(extra.getKey(),"direct","https://example.org/fixture.mp4").getUrl().isEmpty(),"external play URL missing");
  require(VodConfig.getCid()==cid&&VodConfig.get().getHome().getKey().equals(homeKey)&&Config.vod().getUrl().equals(BASE+"/home"),"search changed selected config/home/CID");
  Files.writeString(new java.io.File(getTargetContext().getFilesDir(),"search-key.txt").toPath(),extra.getKey());
  report.putInt("searchedNodes",totals[1]);report.putInt("failedNodes",totals[2]);report.putBoolean("dedupAndDisabled",true);report.putBoolean("nestedDepotAndCycle",true);report.putBoolean("externalDetailAndPlayUrl",true);report.putBoolean("homeAndCidUnchanged",true);
 }
 private void restored() throws Exception {
  String key=Files.readString(new java.io.File(getTargetContext().getFilesDir(),"search-key.txt").toPath());
  Site site=VodConfig.get().getSite(key);
  require(site.getApi().equals(BASE+"/cms/extra"),"external source not restored after process restart");
  require(SearchSources.context(key).getFlags().contains("extraflag"),"context not restored");
  require(!SiteApi.detailContent(key,"hit").getVod().getFlags().isEmpty(),"restored detail unavailable");
  report.putBoolean("restartSourceIdentity",true);
 }
 private void live() throws Exception {
  List<Site> sites=SearchSources.initialSites();
  for(String word:List.of("龙餐馆","戒色")){
   boolean found=false;List<String> names=new ArrayList<>();
   for(Site site:sites){
    if(!Set.of("光速","豪华","红牛").contains(site.getName()))continue;
    try{
     Result r=new MobileSearchTask(site,word).call();
     if(r.getList().isEmpty())continue;
     String name=r.getList().get(0).getName();
     require(name.contains(word),"unrelated live result");
     Result detail=SiteApi.detailContent(site.getKey(),r.getList().get(0).getId());
     require(!detail.getVod().getFlags().isEmpty(),"live detail has no episodes");
     names.add(site.getName()+":"+name);found=true;break;
    }catch(Exception e){report.putString("lastLiveError",e.toString());}
   }
   require(found,"no live result for "+word);report.putString(word,String.join(",",names));
  }
 }
 private void audit() throws Exception {
  CountDownLatch ready=new CountDownLatch(1);String[] loadError={null};
  runOnMainSync(()->VodConfig.load(Config.find("assets://sources/merged.json","audit pool",0),new Callback(){public void success(){ready.countDown();}public void error(String e){loadError[0]=e;ready.countDown();}}));
  require(ready.await(45,TimeUnit.SECONDS)&&loadError[0]==null,"audit config: "+loadError[0]);
  String word=args.getString("keyword","老婆是会长大人");
  java.io.File output=new java.io.File(getTargetContext().getFilesDir(),"keyword-audit.jsonl");
  java.util.Set<String> seen=new java.util.HashSet<>();
  List<Site> sites=SearchSources.initialSites().stream().filter(x->x.isSearchable()&&!x.isEmpty()&&seen.add(SearchSources.identity(x))).toList();
  java.util.Map<String,com.google.gson.JsonObject> rows=new ConcurrentHashMap<>();
  CountDownLatch done=new CountDownLatch(1);
  try(java.io.FileWriter writer=new java.io.FileWriter(output)) {
   SearchSession<Site,Result> session=new SearchSession<>(32,15000,Runnable::run,new SearchSession.Listener<>(){
    public void onResult(Site site,Result result){}
    public void onProgress(int finished,int total,int failed,boolean discovering){
     if(finished%20==0)try(java.io.FileWriter progress=new java.io.FileWriter(new java.io.File(getTargetContext().getFilesDir(),"keyword-progress.jsonl"))){for(var row:rows.values())synchronized(row){progress.write(row.toString()+"\n");}}catch(Exception ignored){}
     if(!discovering&&finished==total)done.countDown();
    }
   });
   session.add(sites,site->{
    com.google.gson.JsonObject row=new com.google.gson.JsonObject();
    row.addProperty("key",site.getKey());row.addProperty("name",site.getName());row.addProperty("api",site.getApi());row.addProperty("type",site.getType());row.addProperty("status","queued");rows.put(site.getKey(),row);
    return new java.util.concurrent.Callable<Result>(){public Result call() throws Exception {
     long started=System.currentTimeMillis();synchronized(row){row.addProperty("status","running");}
     try {Result r=new MobileSearchTask(site,word).call();synchronized(row){
      row.addProperty("status",r.getList().isEmpty()?"empty":"results");row.addProperty("count",r.getList().size());
      com.google.gson.JsonArray titles=new com.google.gson.JsonArray();for(var v:r.getList())titles.add(v.getName());row.add("titles",titles);
     }return r;}catch(Throwable e){synchronized(row){row.addProperty("status","error");row.addProperty("error",e.toString());}throw e;}
     finally {synchronized(row){row.addProperty("elapsedMs",System.currentTimeMillis()-started);}}
    }};
   });
   session.finishDiscovery();boolean complete=done.await(900,TimeUnit.SECONDS);session.close();
   for(Site site:sites){var row=rows.get(site.getKey());synchronized(row){if(row.get("status").getAsString().equals("running"))row.addProperty("status","timeout");writer.write(row.toString()+"\n");}}
   report.putInt("sources",sites.size());report.putBoolean("complete",complete);
  }
 }
 @Override public void onStart(){try{switch(args.getString("phase","fixture")){case "audit":audit();break;case "restart":restored();break;case "live":live();break;default:fixture();}report.putString("result","PASS");}catch(Throwable e){report.putString("result","FAIL");report.putString("error",e.toString());}finally{finish(0,report);}}
}
