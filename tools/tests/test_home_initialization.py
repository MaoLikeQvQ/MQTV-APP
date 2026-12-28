"""Offline regression of production MobileHomeFeed across real JVM process restarts.

Uses the project's cached Gson, temporary real files, and isolated Android/network
API doubles. It makes no network requests and does not install or run an APK.
"""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
STUBS = {
    "androidx/annotation/Keep.java": "package androidx.annotation; public @interface Keep {}",
    "android/util/Log.java": """package android.util;
public class Log {
 public static int w(String t,String m,Throwable e){return 0;}
 public static int w(String t,String m){return 0;}
 public static int i(String t,String m){return 0;}
}""",
    "android/os/SystemClock.java": """package android.os;
public class SystemClock {public static long elapsedRealtime(){return System.nanoTime()/1000000;}}""",
    "android/util/AtomicFile.java": """package android.util;
import java.io.*; import java.nio.file.*;
public class AtomicFile {
 private final File file;
 public AtomicFile(File f){file=f;}
 public byte[] readFully() throws IOException{return Files.readAllBytes(file.toPath());}
 public FileOutputStream startWrite() throws IOException{return new FileOutputStream(file+".new");}
 public void finishWrite(FileOutputStream s) throws IOException {
  s.close(); Files.move(Path.of(file+".new"),file.toPath(),StandardCopyOption.REPLACE_EXISTING);
 }
 public void failWrite(FileOutputStream s){try{s.close();}catch(IOException ignored){} new File(file+".new").delete();}
}""",
    "com/fongmi/android/tv/App.java": """package com.fongmi.android.tv;
public class App {
 private static final App APP=new App(); private static final com.google.gson.Gson GSON=new com.google.gson.Gson();
 public static App get(){return APP;} public static com.google.gson.Gson gson(){return GSON;}
 public java.io.File getFilesDir(){return new java.io.File(System.getProperty("test.data"));}
}""",
    "com/github/catvod/utils/Crypto.java": """package com.github.catvod.utils;
public class Crypto {
 public static String md5(String s){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(Exception e){throw new RuntimeException(e);}}
}""",
    "com/github/catvod/utils/Prefers.java": """package com.github.catvod.utils;
import java.util.*;import java.io.*;
public class Prefers {
 private static final Properties values=new Properties();
 private static File file(){return new File(System.getProperty("test.data"),"preferences.properties");}
 static {if(file().exists())try(var in=new FileInputStream(file())){values.load(in);}catch(Exception e){throw new RuntimeException(e);}}
 private static void persist(){try(var out=new FileOutputStream(file())){values.store(out,"");}catch(Exception e){throw new RuntimeException(e);}}
 public static String getString(String k){return values.getProperty(k,"");}
 public static boolean getBoolean(String k){return Boolean.parseBoolean(values.getProperty(k,"false"));}
 public static void put(String k,Object value){values.setProperty(k,value.toString());persist();}
 public static Prefers getPrefers(){return new Prefers();} public Prefers edit(){return this;}
 public Prefers putBoolean(String k,boolean b){values.setProperty(k,String.valueOf(b));return this;}
 public boolean commit(){persist();return true;}
}""",
    "com/fongmi/android/tv/bean/Class.java": """package com.fongmi.android.tv.bean;
public class Class {
 @com.google.gson.annotations.SerializedName("type_id") private String id;
 @com.google.gson.annotations.SerializedName("type_name") private String name;
 public String getTypeId(){return id;} public String getTypeName(){return name;}
 public void setTypeId(String s){id=s;} public void setTypeName(String s){name=s;}
}""",
    "com/fongmi/android/tv/bean/Site.java": """package com.fongmi.android.tv.bean;
public class Site {
 public String getKey(){return "site";} public String getName(){return "site";}
 public int getType(){return 1;} public String getApi(){return "https://source.test/api";}
 public java.util.Map<String,String> getHeader(){return java.util.Map.of();}
}""",
    "com/fongmi/android/tv/bean/Vod.java": """package com.fongmi.android.tv.bean;
public class Vod {
 private String id,pic,typeName,playUrl,siteKey;
 public String getId(){return id;} public String getPic(){return pic;}
 public String getTypeName(){return typeName;} public String getPlayUrl(){return playUrl;}
 public String getSiteKey(){return siteKey;} public void setSite(Site site){siteKey=site.getKey();}
}""",
    "com/fongmi/android/tv/bean/Result.java": """package com.fongmi.android.tv.bean;
public class Result {
 private java.util.List<Vod> list=new java.util.ArrayList<>();
 @com.google.gson.annotations.SerializedName("class") private java.util.List<Class> types=new java.util.ArrayList<>();
 private int pagecount; private String msg="";
 public java.util.List<Vod> getList(){return list;} public java.util.List<Class> getTypes(){return types;}
 public int getPageCount(){return pagecount;} public Vod getVod(){return list.get(0);}
 public void setMsg(String s){msg=s;}
 public static Result fromType(int type,String json){return com.fongmi.android.tv.App.gson().fromJson(json,Result.class);}
}""",
    "com/fongmi/android/tv/api/config/VodConfig.java": """package com.fongmi.android.tv.api.config;
public class VodConfig {
 public static int id=42;
 public static int getCid(){return id;}
 public com.github.catvod.net.OkHttp httpClient(){return com.github.catvod.net.OkHttp.client();}
}""",
    "com/fongmi/android/tv/api/config/VodSubscriptions.java": """package com.fongmi.android.tv.api.config;
public class VodSubscriptions {public static long revision(){return VodConfig.getCid();}}""",
    "com/fongmi/android/tv/api/config/SearchSources.java": """package com.fongmi.android.tv.api.config;
public class SearchSources {
 public static String revision="v1";
 public static VodConfig context(String key){return new VodConfig();}
 public static java.util.List<com.fongmi.android.tv.bean.Site> initialSites(){return java.util.List.of(new com.fongmi.android.tv.bean.Site());}
 public static String identity(com.fongmi.android.tv.bean.Site site){return revision;}
}""",
    "com/fongmi/android/tv/api/config/ResourceUpdates.java": """package com.fongmi.android.tv.api.config;
public class ResourceUpdates {public static void ensureAvailable(){} public static long lastUpdated(){return 1;}}""",
    "com/fongmi/android/tv/model/PageCache.java": """package com.fongmi.android.tv.model;
public class PageCache {
 public static final long MAX_AGE=86400000L;
 private static final java.util.Map<String,Entry> entries=new java.util.concurrent.ConcurrentHashMap<>();
 public record Entry(com.fongmi.android.tv.bean.Result result){public boolean fresh(){return true;}}
 public static Entry read(String key){return entries.get(key);}
 public static void write(String key,com.fongmi.android.tv.bean.Result result){entries.put(key,new Entry(result));}
 public static void clear(){entries.clear();}
}""",
    "okhttp3/HttpUrl.java": """package okhttp3;
public class HttpUrl {
 public final String base; public final java.util.Map<String,String> parameters;
 public HttpUrl(String base,java.util.Map<String,String> p){this.base=base;parameters=p;}
 public static HttpUrl get(String s){return new HttpUrl(s,java.util.Map.of());}
 public Builder newBuilder(){return new Builder(base,parameters);}
 public String toString(){return base+parameters;}
 public static class Builder {
  private final String base; private final java.util.Map<String,String> p;
  public Builder(String b,java.util.Map<String,String> params){base=b;p=new java.util.LinkedHashMap<>(params);}
  public Builder removeAllQueryParameters(String k){p.remove(k);return this;}
  public Builder setQueryParameter(String k,String v){p.put(k,v);return this;}
  public HttpUrl build(){return new HttpUrl(base,p);}
 }
}""",
    "okhttp3/Request.java": """package okhttp3;
public class Request {
 public HttpUrl url; public static class Builder {
  private final Request r=new Request(); public Builder url(String s){r.url=HttpUrl.get(s);return this;}
  public Builder url(HttpUrl u){r.url=u;return this;} public Builder header(String k,String v){return this;}
  public Request build(){return r;}
 }
}""",
    "okhttp3/Response.java": """package okhttp3;
public class Response implements AutoCloseable {
 private final String text; public Response(String s){text=s;} public boolean isSuccessful(){return true;}
 public int code(){return 200;} public Body body(){return new Body(text);} public void close(){}
 public static class Body {
  private final String s; Body(String text){s=text;} public String string(){return s;}
  public java.io.InputStream byteStream(){return new java.io.ByteArrayInputStream(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 }
}""",
    "okhttp3/Call.java": """package okhttp3;
public class Call {
 private final Request request; public Call(Request r){request=r;}
 public Timeout timeout(){return new Timeout();}
 public static class Timeout {public Timeout timeout(long n,java.util.concurrent.TimeUnit unit){return this;}}
 public Response execute() throws java.io.IOException{return com.github.catvod.net.OkHttp.respond(request);}
}""",
    "com/github/catvod/net/OkHttp.java": r'''package com.github.catvod.net;
import okhttp3.*;
public class OkHttp {
 public static boolean forbidden; public static String failCategory;
 public static final java.util.List<String> calls=java.util.Collections.synchronizedList(new java.util.ArrayList<>());
 public static OkHttp client(){return new OkHttp();} public Call newCall(Request r){return new Call(r);}
 public static Response respond(Request r) throws java.io.IOException {
  calls.add(r.url.toString());
  if(forbidden)throw new java.io.IOException("network forbidden during restored launch");
  if(r.url.base.contains("media.test"))return new Response("#EXTM3U\n#EXTINF:4,\na.ts\n");
  String category=r.url.parameters.get("t");
  if(category!=null && category.equals(failCategory))throw new java.io.IOException("simulated category failure");
  String video="{\"id\":\"sample\",\"pic\":\"https://image.test/p.jpg\",\"typeName\":\"电影\",\"playUrl\":\"line$https://media.test/a.m3u8\"}";
  if(category==null && !r.url.parameters.containsKey("ids"))
   return new Response("{\"list\":[],\"class\":[{\"type_id\":\"movie\",\"type_name\":\"电影\"},{\"type_id\":\"anime\",\"type_name\":\"动漫\"},{\"type_id\":\"variety\",\"type_name\":\"综艺\"}]}");
  return new Response("{\"list\":["+video+"],\"pagecount\":2}");
 }
}''',
    "HomeInitializationTest.java": r'''import com.fongmi.android.tv.api.config.MobileHomeFeed;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.model.PageCache;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Prefers;
public class HomeInitializationTest {
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 static void clearMemory() throws Exception {
  var field=MobileHomeFeed.class.getDeclaredField("selections");field.setAccessible(true);
  ((java.util.Map<?,?>)field.get(null)).clear();PageCache.clear();
 }
 public static void main(String[] args) throws Exception {
  try{run(args[0]);System.out.println("PASS "+args[0]);}
  finally {
   var f=MobileHomeFeed.class.getDeclaredField("requests");f.setAccessible(true);
   ((java.util.concurrent.ExecutorService)f.get(null)).shutdownNow();
  }
 }
 static void run(String mode) throws Exception {
  if(mode.equals("initial")) {
   check(!MobileHomeFeed.initialized(),"fresh install must require initialization");
   MobileHomeFeed.initialize((done,total,name)->{});
   check(MobileHomeFeed.initialized(),"all four channels and durable snapshots must mark ready");
   check(OkHttp.calls.stream().anyMatch(s->s.contains("media.test")),"initialization must actually verify media sample");
   for(var tab:MobileHomeFeed.tabs()) {
    String key="mobile_home_selection_v2:42:"+tab.getTypeId();
    var json=com.google.gson.JsonParser.parseString(Prefers.getString(key)).getAsJsonObject();
    json.addProperty("checkedAt",0L);Prefers.put(key,json.toString());
   }
  } else if(mode.equals("restored")) {
   clearMemory();OkHttp.forbidden=true;
   check(MobileHomeFeed.initialized(),"persisted initialization must survive process restart and old checkedAt");
   for(var tab:MobileHomeFeed.tabs())check(!MobileHomeFeed.page(tab.getTypeId(),"1",false).getList().isEmpty(),"restore all first pages");
   check(OkHttp.calls.isEmpty(),"restored launch must not test or fetch any source after ordinary cache was removed");
  } else if(mode.equals("switch")) {
   check(MobileHomeFeed.initialized(),"subscription A must restore");
   com.fongmi.android.tv.api.config.VodConfig.id=43;
   MobileHomeFeed.invalidateRuntime();
   check(!MobileHomeFeed.initialized(),"A's completed marker cannot initialize subscription B");
   com.fongmi.android.tv.api.config.VodConfig.id=42;
   check(MobileHomeFeed.initialized(),"switch back to A restores its snapshots");
   check(OkHttp.calls.isEmpty(),"a switch check must not fetch listings");
  } else if(mode.equals("categories")) {
   String channel=MobileHomeFeed.PREFIX+"anime";
   String pref="mobile_home_selection_v2:42:"+channel;
   var saved=com.google.gson.JsonParser.parseString(Prefers.getString(pref)).getAsJsonObject();
   saved.add("categories",com.google.gson.JsonParser.parseString("[{\"type_id\":\"cn\",\"type_name\":\"中国动漫\"},{\"type_id\":\"jp\",\"type_name\":\"日本动漫\"},{\"type_id\":\"krjp\",\"type_name\":\"日韩动漫\"}]"));
   Prefers.put(pref,saved.toString());clearMemory();OkHttp.calls.clear();
   var categories=MobileHomeFeed.animeCategories();
   check(categories.size()==4 && categories.get(3).getTypeName().equals("日韩动漫"),"preserve actual categories, do not relabel regions");
   check(OkHttp.calls.isEmpty(),"category menu must be local");
   MobileHomeFeed.page(channel,"1",false,"cn");
   check(OkHttp.calls.size()==1 && OkHttp.calls.get(0).contains("t=cn"),"only selected category requested");
   MobileHomeFeed.page(channel,"1",false,"jp");
   check(OkHttp.calls.size()==2 && OkHttp.calls.get(1).contains("t=jp"),"separate category caches");
   OkHttp.forbidden=true;
   MobileHomeFeed.page(channel,"1",false,"cn");
   check(OkHttp.calls.size()==2,"returning category must reuse cache");
   try{MobileHomeFeed.page(channel,"1",false,"missing");throw new AssertionError("unsupported category accepted");}
   catch(java.io.IOException expected){}
  } else if(mode.equals("refresh")) {
   MobileHomeFeed.page(MobileHomeFeed.PREFIX+"movie","1",true);
   check(!OkHttp.calls.isEmpty(),"pull refresh must refresh category listing");
   check(OkHttp.calls.stream().allMatch(s->s.contains("t=movie") && !s.contains("ids=") && !s.contains("media.test")),
    "pull refresh must not repeat category metadata/detail/media source checks");
  } else if(mode.equals("identity")) {
   SearchSources.revision="v2";
   check(!MobileHomeFeed.initialized(),"changed source identity must invalidate prior assignments");
  } else if(mode.equals("partial")) {
   OkHttp.failCategory="anime";
   try{MobileHomeFeed.initialize((done,total,name)->{});throw new AssertionError("partial initialization must fail");}
   catch(java.io.IOException expected){}
   check(!Prefers.getBoolean("mobile_home_initialized_v2:42") && !MobileHomeFeed.initialized(),"partial state must not be complete");
   int before=OkHttp.calls.size();OkHttp.failCategory=null;clearMemory();
   MobileHomeFeed.initialize((done,total,name)->{
    if(done==1)check(OkHttp.calls.size()==before,"retry must reuse completed recommendation snapshot");
   });
   check(MobileHomeFeed.initialized(),"retry must finish remaining channels");
  } else if(mode.equals("disk_failure")) {
   java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("test.data"),"mobile-home"),"blocks directory");
   try{MobileHomeFeed.initialize((done,total,name)->{});throw new AssertionError("snapshot write failure must fail setup");}
   catch(java.io.IOException expected){}
   check(!Prefers.getBoolean("mobile_home_initialized_v2:42"),"snapshot failure must not mark setup complete");
  } else if(mode.equals("final_interrupted")) {
   try{
    MobileHomeFeed.initialize((done,total,name)->{if(done==total)Thread.currentThread().interrupt();});
    throw new AssertionError("cancellation before completion commit must fail setup");
   } catch(InterruptedException expected){}
   finally{Thread.interrupted();}
   check(!Prefers.getBoolean("mobile_home_initialized_v2:42"),"cancellation before commit must not mark setup complete");
  } else if(mode.equals("interrupted")) {
   Thread.currentThread().interrupt();
   try{MobileHomeFeed.initialize((done,total,name)->{});throw new AssertionError("interrupted setup must fail");}
   catch(InterruptedException expected){}
   finally{Thread.interrupted();}
   check(!Prefers.getBoolean("mobile_home_initialized_v2:42") && OkHttp.calls.isEmpty(),"interrupted setup must not fetch or mark ready");
  } else if(mode.equals("corrupt")) {
   var channel=MobileHomeFeed.tabs().get(0).getTypeId();
   var path=new java.io.File(new java.io.File(System.getProperty("test.data"),"mobile-home"),com.github.catvod.utils.Crypto.md5("42:"+channel)+".json");
   java.nio.file.Files.writeString(path.toPath(),"corrupt");
   check(!MobileHomeFeed.initialized(),"complete marker alone must not hide corrupted snapshot");
  } else throw new AssertionError("Unknown mode "+mode);
 }
}''',
}


class HomeInitializationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        candidates = sorted((Path.home() / ".gradle/caches/modules-2/files-2.1/com.google.code.gson/gson").glob("*/*/gson-*.jar"))
        candidates = [p for p in candidates if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
        if not candidates:
            raise unittest.SkipTest("No cached project Gson jar; run the Android build first")
        # Gson 2.14 supports records used by the production source.
        cls.gson = next((p for p in candidates if p.name == "gson-2.14.0.jar"), candidates[-1])
        cls.temp = tempfile.TemporaryDirectory(prefix="tv-home-initialization-")
        cls.folder = Path(cls.temp.name)
        paths = []
        for name, source in STUBS.items():
            path = cls.folder / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
            paths.append(str(path))
        java_home = os.environ.get("JAVA_HOME")
        cls.java = str(Path(java_home) / "bin/java") if java_home else "java"
        javac = str(Path(java_home) / "bin/javac") if java_home else "javac"
        subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(cls.gson), "-d", str(cls.folder), *paths,
                        str(ROOT / "core/tv-core/src/main/java/com/fongmi/android/tv/api/config/MobileHomeFeed.java")],
                       check=True, text=True)

    @classmethod
    def tearDownClass(cls):
        cls.temp.cleanup()

    def run_mode(self, directory, mode):
        directory.mkdir(parents=True, exist_ok=True)
        completed = subprocess.run([self.java, f"-Dtest.data={directory}", "-cp", f"{self.folder}{os.pathsep}{self.gson}",
                                    "HomeInitializationTest", mode], capture_output=True, text=True, timeout=20)
        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
        self.assertIn("PASS " + mode, completed.stdout)

    def test_process_restart_uses_persistent_first_pages_without_network(self):
        data = self.folder / "restart-data"
        self.run_mode(data, "initial")
        self.run_mode(data, "restored")
        self.run_mode(data, "switch")
        self.run_mode(data, "refresh")
        self.run_mode(data, "identity")
        self.run_mode(data, "corrupt")

    def test_partial_initialization_and_retry(self):
        self.run_mode(self.folder / "partial-data", "partial")

    def test_anime_categories_use_local_metadata_and_isolated_cache(self):
        data = self.folder / "categories-data"
        self.run_mode(data, "initial")
        self.run_mode(data, "categories")

    def test_snapshot_failure_and_interruption_do_not_mark_complete(self):
        self.run_mode(self.folder / "failed-disk-data", "disk_failure")
        self.run_mode(self.folder / "interrupted-data", "interrupted")
        self.run_mode(self.folder / "final-interrupted-data", "final_interrupted")


if __name__ == "__main__":
    unittest.main()
