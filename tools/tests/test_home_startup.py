"""Run the current Android bootstrap and home service offline, without a UI or network."""
import json
import os
import runpy
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SERVICE = ROOT / "core/tv-core/src/main/java/com/fongmi/android/tv/webui/service"
SEARCH_FIXTURES = ROOT / "tools/react-native/search-fixtures/com/fongmi/android/tv"


def method_source(source, signature):
    start = source.index(signature)
    brace = source.index("{", start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


# Only the Android and repository boundaries are replaced. NativeHomeService and
# NativeAppInput are compiled intact. The bootstrap methods come from NativeAppService.
PLATFORM = runpy.run_path(str(Path(__file__).with_name("test_home_initialization.py")))["STUBS"]
STUBS = {
    "Log.java": PLATFORM["android/util/Log.java"],
    "App.java": PLATFORM["com/fongmi/android/tv/App.java"].replace("getFilesDir", "getCacheDir"),
    "Crypto.java": PLATFORM["com/github/catvod/utils/Crypto.java"],
    "AtomicFile.java": PLATFORM["android/util/AtomicFile.java"].replace(
        "public byte[]", "public void delete(){file.delete();} public byte[]"),
    "Setting.java": """package com.fongmi.android.tv.setting;
public class Setting { public static boolean isIncognito(){return Boolean.getBoolean("test.private");}}""",
    "Vod.java": """package com.fongmi.android.tv.bean;
public class Vod {
 public String id, title, type, typeId;
 public boolean netdisk;
 public Vod(String id,String type,String typeId){this.id=id;this.title=id;this.type=type;this.typeId=typeId;}
 public String getName(){return title;}
 public String getId(){return id;}
 public String getTypeName(){return type;}
 public String getTypeId(){return typeId;}
 public String getParentTypeId(){return "";}
 public String getVodClass(){return "";}
 public String getRemarks(){return "";}
}""",
    "SearchSources.java": """package com.fongmi.android.tv.api.config;
public class SearchSources {public static String identity(com.fongmi.android.tv.bean.Site site){return site.getKey();}}""",
    "UpdateService.java": """package com.fongmi.android.tv.update;
public class UpdateService {public static boolean enabled(){return false;}}""",
    "Task.java": """package com.fongmi.android.tv.utils;
public class Task {
 private static final java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(5);
 public static java.util.concurrent.ExecutorService largeExecutor(){return pool;}
}""",
    "Site.java": """package com.fongmi.android.tv.bean;
public record Site(String getKey) {
 public String getApi(){return getKey;}
 public String getName(){return getKey;}
 public void filterHome(Result result){}
 public Result filterListing(Result result){return result;}
 public boolean isEmpty(){return getKey.isEmpty();}
 public boolean isHide(){return getKey.equals("hidden");}
 public int getType(){return getKey.equals("plugin") ? 3 : 1;}
}""",
    "Result.java": """package com.fongmi.android.tv.bean;
import java.util.List;
public record Result(String title) {
 public record Category(String getTypeId, String getTypeName) { public String getParentId(){return getTypeId.equals("6")?"2":"0";} }
 public List<Category> getTypes(){
  if(title.equals("mixed"))return List.of(new Category("1","篮球"),new Category("2","电影"),
      new Category("3","电视剧"),new Category("4","日本动漫"),new Category("5","伦理片"),new Category("6","动作片"));
  return title.isEmpty()?List.of():List.of(new Category("1", title));
 }
 public List<Vod> getList(){
  if(title.equals("mixed"))return List.of(new Vod("sports","","1"),new Vod("drama","韩剧",""),
      new Vod("adult","电影","5"),new Vod("unknown","",""),new Vod("trailer","电影预告片",""),
      new Vod("variety","日韩综艺",""),new Vod("short","短剧",""),new Vod("ai","AI漫剧",""));
  if(title.startsWith("batch")){
   var items=new java.util.ArrayList<Vod>();
   items.add(new Vod("drama","韩剧",""));
   items.add(new Vod("blocked","体育赛事",""));
   for(int i=0;i<12;i++)items.add(new Vod(title+i,"",""));
   return items;
  }
  return title.isEmpty()?List.of():List.of(new Vod(title,"电影",""));
 }
 public int getPageCount(){return 1;}
 public String getMsg(){return "";}
}""",
    "VodConfig.java": """package com.fongmi.android.tv.api.config;
import com.fongmi.android.tv.bean.Site;
public class VodConfig {
 public static Site home = new Site("");
 public static java.util.List<Site> sites=java.util.List.of();
 public java.util.List<Site> getSites(){return sites;}
 public static VodConfig get(){return new VodConfig();}
 public Site getSite(String key){return new Site(key);}
 public VodConfig getConfig(){return this;}
 public long getTime(){return VodSubscriptions.generation;}
 public Site getHome(){return home;}
}""",
    "VodSubscriptions.java": """package com.fongmi.android.tv.api.config;
public class VodSubscriptions {
 public static long generation;
 public static Exception error;
 public static long revision(){return generation;}
 public static void prepare() throws Exception {if(error!=null)throw error;}
}""",
    "SiteApi.java": """package com.fongmi.android.tv.api;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.*;
public class SiteApi {
 public static int loads, categories;
 public static boolean switchDuringLoad;
 public static boolean unavailable, animeUnavailable, emptyOnce;
 public static boolean slow;
 public static final java.util.concurrent.CountDownLatch cancelled=new java.util.concurrent.CountDownLatch(1);
 public static Result homeContent(Site site) throws InterruptedException {
  loads++;
  if(emptyOnce){emptyOnce=false;return new Result("");}
  if(slow && site==VodConfig.home){
   try {Thread.sleep(12000);}
   catch(InterruptedException stop){cancelled.countDown();throw stop;}
  }
  if(unavailable && site==VodConfig.home)return new Result("");
  if(site.getKey().equals("mixed"))return new Result("mixed");
  if(site.getKey().equals("backup"))return new Result("backup");
  if(switchDuringLoad) VodSubscriptions.generation++;
  return new Result("video-"+loads);
 }
 public static Result categoryContent(String key,String id,String page,boolean filter,java.util.Map<?,?> args){
  categories++;
  if(key.equals("mixed")){
   if(id.equals("1"))return new Result("sports");
   if(id.equals("2"))return new Result("");
   if(id.equals("6"))return new Result("batch2");
   if(animeUnavailable && id.equals("4"))throw new IllegalStateException("anime unavailable");
   return new Result("batch"+id);
  }
  return new Result(key+"-category-"+id);
 }
}""",
}

HARNESS = """package com.fongmi.android.tv.webui.service;
import com.fongmi.android.tv.api.config.*;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.tv.core.TvCore;
import org.json.JSONObject;
class NativeSubscriptions {
 static JSONObject configuration() throws Exception {
  return new JSONObject().put("configured", !VodConfig.home.isEmpty());
 }
}
class NativeSettingsService {static JSONObject get(){return new JSONObject();}}
public class HomeStartupTest {
 private final NativeHomeService home=new NativeHomeService();
 private final NativeVideoMapper mapper=new NativeVideoMapper();
 private final Object CONFIG_LOCK=new Object();
 private void requireAvailable(){}
 private void syncRefreshJob(){}
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}

 // PRODUCTION

 void startup() throws Exception {
  JSONObject blank=bootstrap();
  check(blank.getBoolean("ready")&&!blank.getBoolean("configured"),"unconfigured client must open");
  check(blank.getJSONArray("channels").length()==0&&SiteApi.loads==0,"empty startup fetched a feed");
  VodConfig.home=new Site("site");
  VodSubscriptions.error=new java.io.IOException("failed");
  JSONObject failed=bootstrap();
  check(!failed.getBoolean("ready")&&!failed.getString("error").isBlank(),"missing retry message");
  VodSubscriptions.error=null;
  JSONObject ready=bootstrap();
  check(ready.getBoolean("ready")&&ready.getBoolean("configured")&&ready.getString("error").isEmpty(),"retry failed");
  check(ready.getJSONArray("channels").length()==1&&SiteApi.loads==0,"startup fetched feed before request");
  VodSubscriptions.error=new InterruptedException();
  try {bootstrap();throw new AssertionError("cancelled startup reported readiness");}
  catch(InterruptedException expected){}
 }

 String load(boolean refresh) throws Exception {
  JSONObject params=new JSONObject().put("channel","recommend").put("refresh",refresh);
  return home.load(params,mapper).getJSONArray("items").getJSONObject(0).getString("title");
 }
 void cachedHome() throws Exception {
  VodConfig.home=new Site("site");
  check(load(false).equals("video-1"),"initial load failed");
  check(bootstrap().getJSONArray("channels").length()==2,"startup lost previously loaded categories");
  check(load(false).equals("video-1")&&SiteApi.loads==1,"unchanged config reloaded the feed");
  check(load(true).equals("video-2"),"explicit refresh ignored");
  VodSubscriptions.generation++;
  check(home.channels().length()==1,"old categories leaked after subscription switch");
  check(load(false).equals("video-3"),"same site key reused previous subscription");
  VodConfig.home=new Site("other");
  check(load(false).equals("video-4"),"site switch reused old data");
  SiteApi.switchDuringLoad=true;
  try {load(true);throw new AssertionError("stale home response accepted");}
  catch(IllegalArgumentException expected){check(expected.getMessage().contains("订阅"),"unexpected error");}
  SiteApi.switchDuringLoad=false;
  check(load(false).equals("video-6"),"new subscription could not recover");
 }
 void fallback() throws Exception {
  VodConfig.home=new Site("preferred");
  SiteApi.unavailable=true;
  try {load(false);throw new AssertionError("empty home accepted");}
  catch(IllegalArgumentException expected){check(SiteApi.loads==2,"missing or unbounded retry");}
  SiteApi.loads=0;
  VodConfig.sites=java.util.List.of(VodConfig.home,new Site("plugin"),new Site("hidden"),new Site("backup"));
  check(load(false).equals("backup")&&SiteApi.loads==2,"did not retry with eligible source");
  check(VodConfig.home.getKey().equals("preferred"),"fallback changed preference");
  var page=home.load(new JSONObject().put("channel","category:1"),mapper);
  check(page.getString("homeSiteKey").equals("backup"),"wrong category source");
  check(page.getJSONArray("items").getJSONObject(0).getString("title").equals("backup-category-1"),"mixed feeds");
  SiteApi.unavailable=false;
  check(load(true).equals("video-3"),"refresh did not restore preferred site");
  SiteApi.slow=true;
  check(load(true).equals("backup"),"slow home blocked a working backup");
  check(SiteApi.cancelled.await(2, java.util.concurrent.TimeUnit.SECONDS),"losing request was left running");
 }
 void recovery(String scenario) throws Exception {
  VodConfig.home=new Site("mixed");
  SiteApi.emptyOnce=scenario.equals("transient");
  SiteApi.unavailable=!SiteApi.emptyOnce;
  var request=new JSONObject().put("channel","recommend");
  if(scenario.equals("tooOld")){
   try {home.load(request,mapper);throw new AssertionError("expired content reused");}
   catch(IllegalArgumentException expected){check(SiteApi.loads==2,"unexpected retry count");}
   return;
  }
  var result=home.load(request,mapper);
  check(result.getJSONArray("items").length()==11 && result.getJSONArray("sections").length()==3,"lost sections");
  if(scenario.equals("transient")){
   check(SiteApi.loads==2&&!result.optBoolean("stale"),"transient failure did not recover");
  } else {
   check(SiteApi.loads==1&&SiteApi.categories==0&&result.optBoolean("stale"),"stale fallback hit network");
   SiteApi.unavailable=false;
   check(!home.load(request.put("refresh",true),mapper).optBoolean("stale"),"could not recover from cache");
  }
 }
 void recommendations() throws Exception {
  VodConfig.home=new Site("mixed");
  var request=new JSONObject().put("channel","recommend");
  var result=home.load(request,mapper);
  var items=result.getJSONArray("items");
  check(items.length()==11 && items.getJSONObject(0).getString("title").equals("batch20")
    && items.getJSONObject(1).getString("title").equals("drama")
    && items.getJSONObject(2).getString("title").equals("batch40"),"missing mixed selection");
  var sections=result.getJSONArray("sections");
  check(sections.length()==3,"missing category sections");
  var seen=new java.util.HashSet<String>();
  for(int i=-1;i<sections.length();i++){
   var list=i<0?items:sections.getJSONObject(i).getJSONArray("items");
   for(int j=0;j<list.length();j++){
    String title=list.getJSONObject(j).getString("title");
    check(title.equals("drama") || title.startsWith("batch"),"excluded item: "+title);
    check(seen.add(title),"duplicate item: "+title);
    if(i>=0)check(title.startsWith("batch"+(i+2)),"wrong group: "+title);
   }
  }
  check(seen.size()==37,"lost eligible videos");
  SiteApi.animeUnavailable=true;
  check(home.load(request,mapper).getJSONArray("sections").length()==3,"lost cached group");
  check(home.load(request.put("refresh",true),mapper).getJSONArray("sections").length()==2,
      "one failed category must not discard the rest");
  var sports=home.load(new JSONObject().put("channel","category:1"),mapper);
  check(sports.getJSONArray("items").getJSONObject(0).getString("title").equals("sports"),"changed category page");
 }
 void disk(String scenario) throws Exception {
  VodConfig.home=new Site("site");
  check(load(false).equals("video-1"),"missing recommendation");
  JSONObject category=new JSONObject().put("channel","category:1");
  check(home.load(category,mapper).getJSONArray("items").length()==1,"missing category");
  boolean both=scenario.equals("write")||scenario.equals("private")||scenario.equals("corrupt");
  check(SiteApi.loads==(scenario.equals("read")?0:1),"unexpected home fetch: "+scenario);
  check(SiteApi.categories==(both?1:0),"unexpected category fetch: "+scenario);
 }
 public static void main(String[] args) throws Exception {
  var test=new HomeStartupTest();
  try {
   if(args[0].equals("fallback"))test.fallback();
   else if(args[0].equals("startup"))test.startup();
   else if(args[0].equals("cache"))test.cachedHome();
   else if(args[0].equals("recommendations"))test.recommendations();
   else if(java.util.Set.of("transient","stale","tooOld").contains(args[0]))test.recovery(args[0]);
   else test.disk(args[0]);
  } finally {com.fongmi.android.tv.utils.Task.largeExecutor().shutdownNow();}
 }
}
"""


class HomeStartupTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cache = Path.home() / ".gradle/caches/modules-2/files-2.1/org.json/json"
        jar = os.environ.get("JSON_JAR") or next(cache.glob("*/*/json-*.jar"), None)
        if not jar:
            raise RuntimeError("Set JSON_JAR to the resolved org.json JAR")
        home = os.environ.get("JAVA_HOME")
        javac = str(Path(home) / "bin/javac") if home else "javac"
        cls.java = str(Path(home) / "bin/java") if home else "java"
        temporary = tempfile.TemporaryDirectory(prefix="tv-home-startup-")
        cls.addClassCleanup(temporary.cleanup)
        folder = Path(temporary.name)
        cls.folder = folder
        gson = sorted((cache.parents[1] / "com.google.code.gson/gson").glob("*/*/gson-*.jar"))[-1]
        jar = str(jar) + os.pathsep + str(gson)
        cls.classpath = str(folder) + os.pathsep + str(jar)
        production = (SERVICE / "NativeAppService.java").read_text()
        methods = "\n".join(method_source(production, signature) for signature in
                            ("private JSONObject bootstrap()", "private void prepare()"))
        harness = HARNESS.replace("// PRODUCTION", methods)
        for name, source in {**STUBS, "HomeStartupTest.java": harness}.items():
            (folder / name).write_text(source, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-cp", jar, "-d", folder,
                        *folder.glob("*.java"), SERVICE.parents[1] / "api/policy/SourcePolicy.java",
                        SERVICE / "HomeRecommendations.java",
                        SEARCH_FIXTURES / "webui/service/NativeVideoMapper.java",
                        ROOT / "tools/tests/fixtures/com/fongmi/tv/core/TvCore.java",
                        SERVICE.parents[1] / "model/PageCache.java",
                        SERVICE / "NativeAppInput.java", SERVICE / "NativeHomeService.java"], check=True)

    def run_case(self, case):
        subprocess.run([self.java, f"-Dtest.data={self.folder / self._testMethodName}",
                        "-Dtest.private=" + str(case == "private").lower(), "-cp", self.classpath,
                        "com.fongmi.android.tv.webui.service.HomeStartupTest", case], check=True, timeout=15)

    def test_restart_age_and_corruption(self):
        self.run_case("write")
        directory = self.folder / self._testMethodName / "vod-pages"
        files = list(directory.glob("*.json"))
        self.assertEqual(len(files), 2)
        for minutes, case in [(10, "read"), (21, "expired")]:
            for path in files:
                value = json.loads(path.read_text())
                value["savedAt"] -= minutes * 60000
                path.write_text(json.dumps(value))
            self.run_case(case)
        self.run_case("private")
        for path in files:
            path.write_text("{")
        self.run_case("corrupt")
        self.run_case("read")

    def test_unconfigured_startup_failure_retry_and_cancel(self):
        self.run_case("startup")

    def test_cached_home_refresh_and_subscription_switch(self):
        self.run_case("cache")

    def test_empty_home_uses_temporary_source_and_recovers(self):
        self.run_case("fallback")

    def test_recommendations_use_allowed_categories_and_keep_partial_results(self):
        self.run_case("recommendations")

    def test_transient_failure_retries_and_stale_home_has_a_limit(self):
        self.run_case("transient")
        directory = self.folder / self._testMethodName / "vod-pages"
        for hours, case in [(7, "stale"), (25, "tooOld")]:
            for path in directory.glob("*.json"):
                value = json.loads(path.read_text())
                value["savedAt"] -= hours * 3600000
                path.write_text(json.dumps(value))
            self.run_case(case)


if __name__ == "__main__":
    unittest.main()
