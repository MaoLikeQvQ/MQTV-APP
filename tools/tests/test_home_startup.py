"""Run the current Android bootstrap and home service offline, without a UI or network."""
import os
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
STUBS = {
    "Log.java": """package android.util;
public class Log {public static int w(String tag, String message) {return 0;}}""",
    "UpdateService.java": """package com.fongmi.android.tv.update;
public class UpdateService {public static boolean enabled(){return false;}}""",
    "Site.java": """package com.fongmi.android.tv.bean;
public record Site(String getKey) {public boolean isEmpty(){return getKey.isEmpty();}}""",
    "Result.java": """package com.fongmi.android.tv.bean;
import java.util.List;
public record Result(String title) {
 public record Category(String getTypeId, String getTypeName) {}
 public List<Category> getTypes(){return List.of(new Category("1", title));}
 public List<Vod> getList(){return List.of(new Vod("id",title,false));}
 public int getPageCount(){return 1;}
 public String getMsg(){return "";}
}""",
    "VodConfig.java": """package com.fongmi.android.tv.api.config;
import com.fongmi.android.tv.bean.Site;
public class VodConfig {
 public static Site home = new Site("");
 public static VodConfig get(){return new VodConfig();}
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
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.*;
public class SiteApi {
 public static int loads;
 public static boolean switchDuringLoad;
 public static Result homeContent(Site site){
  loads++;
  if(switchDuringLoad) VodSubscriptions.generation++;
  return new Result("video-"+loads);
 }
 public static Result categoryContent(String key,String id,String page,boolean filter,java.util.Map<?,?> args){
  return new Result("category-"+id);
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
 public static void main(String[] args) throws Exception {
  var test=new HomeStartupTest();
  if(args[0].equals("startup"))test.startup();else test.cachedHome();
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
        cls.classpath = str(folder) + os.pathsep + str(jar)
        production = (SERVICE / "NativeAppService.java").read_text()
        methods = "\n".join(method_source(production, signature) for signature in
                            ("private JSONObject bootstrap()", "private void prepare()"))
        harness = HARNESS.replace("// PRODUCTION", methods)
        for name, source in {**STUBS, "HomeStartupTest.java": harness}.items():
            (folder / name).write_text(source, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-cp", jar, "-d", folder,
                        *folder.glob("*.java"), SEARCH_FIXTURES / "bean/Vod.java",
                        SEARCH_FIXTURES / "webui/service/NativeVideoMapper.java",
                        ROOT / "tools/tests/fixtures/com/fongmi/tv/core/TvCore.java",
                        SERVICE / "NativeAppInput.java", SERVICE / "NativeHomeService.java"], check=True)

    def run_case(self, case):
        subprocess.run([self.java, "-cp", self.classpath,
                        "com.fongmi.android.tv.webui.service.HomeStartupTest", case], check=True, timeout=15)

    def test_unconfigured_startup_failure_retry_and_cancel(self):
        self.run_case("startup")

    def test_cached_home_refresh_and_subscription_switch(self):
        self.run_case("cache")


if __name__ == "__main__":
    unittest.main()
