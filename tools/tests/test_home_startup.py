"""Run production startup state logic offline; no APK install, build or network.

The ViewModel is compiled intact with lifecycle/task doubles. The config-event
handler is compiled directly from HomeActivity with event/UI boundaries doubled;
this is logic regression coverage, not Android splash or rendering evidence.
"""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


def method_source(source, signature):
    start = source.index(signature)
    brace = source.index("{", start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


class HomeStartupTest(unittest.TestCase):
    def test_cached_launch_is_silent_first_use_and_failure_still_show_setup(self):
        self.compile_and_run({
            "androidx/lifecycle/ViewModel.java": "package androidx.lifecycle; public class ViewModel {protected void onCleared(){}}",
            "androidx/lifecycle/LiveData.java": """package androidx.lifecycle;
public class LiveData<T>{protected T value; public T getValue(){return value;}}""",
            "androidx/lifecycle/MutableLiveData.java": """package androidx.lifecycle;
public class MutableLiveData<T> extends LiveData<T>{
 public static final java.util.List<Object> emitted=new java.util.ArrayList<>();
 public MutableLiveData(T initial){setValue(initial);}
 public void setValue(T item){value=item;emitted.add(item);} public void postValue(T item){setValue(item);}
}""",
            "android/util/Log.java": "package android.util; public class Log {public static int w(String t,String m,Throwable e){return 0;}}",
            "com/fongmi/android/tv/App.java": """package com.fongmi.android.tv;
public class App {public static App get(){return new App();}
 public String getString(int key,Object...args){return "string-"+key;}}
""",
            "com/fongmi/android/tv/R.java": """package com.fongmi.android.tv;
public class R {public static class string {
 public static final int phone_init_checking=1,phone_init_downloading=2,phone_init_saving=3,
 phone_init_channel=4,phone_init_done=5,phone_init_failed=6;}}
""",
            "com/fongmi/android/tv/api/BundledSources.java": """package com.fongmi.android.tv.api;
public class BundledSources {public static boolean fail;public static int calls;
 public static void seed(){calls++;if(fail)throw new IllegalStateException("simulated local read error");}}
""",
            "com/fongmi/android/tv/api/config/ResourceUpdates.java": """package com.fongmi.android.tv.api.config;
public class ResourceUpdates {public static int calls;public static void ensureAvailable(){calls++;}}
""",
            "com/fongmi/android/tv/api/config/MobileHomeFeed.java": """package com.fongmi.android.tv.api.config;
public class MobileHomeFeed {
 public static boolean ready;public static boolean fail;public static int checks,initializations;
 public static boolean initialized(){checks++;return ready;}
 public interface InitializationProgress {void channel(int done,int total,String name);}
 public static void initialize(InitializationProgress progress) throws Exception {
  initializations++;progress.channel(0,4,"推荐");
  if(fail)throw new java.io.IOException("simulated source failure");
  for(int i=1;i<=4;i++)progress.channel(i,4,"");ready=true;
 }
}
""",
            "com/fongmi/android/tv/utils/Task.java": """package com.fongmi.android.tv.utils;
public class Task {
 public static int submissions;public static java.util.concurrent.FutureTask<Void> pending;
 public static java.util.concurrent.Future<?> submit(Runnable task){
  submissions++;pending=new java.util.concurrent.FutureTask<>(task,null);return pending;
 }
 public static void run(){pending.run();}
}
""",
            "HomeStartupTest.java": """
import com.fongmi.android.tv.model.HomeInitializationViewModel;
import com.fongmi.android.tv.model.HomeInitializationViewModel.State;
import com.fongmi.android.tv.api.config.MobileHomeFeed;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.BundledSources;
import com.fongmi.android.tv.utils.Task;
import androidx.lifecycle.MutableLiveData;
public class HomeStartupTest {
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 static void reset(){MutableLiveData.emitted.clear();MobileHomeFeed.ready=false;MobileHomeFeed.fail=false;
  MobileHomeFeed.checks=0;MobileHomeFeed.initializations=0;ResourceUpdates.calls=0;Task.submissions=0;BundledSources.fail=false;}
 public static void main(String[] args){
  reset();MobileHomeFeed.ready=true;
  var cached=new HomeInitializationViewModel();cached.start();cached.start();
  check(Task.submissions==1,"duplicate start must share the running local check");
  check(!cached.state().getValue().showInitialization() && cached.state().getValue().message().isEmpty(),
   "local record check must not show initialization UI or reading-local copy");
  Task.run();
  check(cached.state().getValue().ready(),"valid persisted records must enter home");
  check(MutableLiveData.emitted.stream().map(s->(State)s).noneMatch(State::showInitialization),
   "cached launch must never emit visible setup");
  check(ResourceUpdates.calls==0&&MobileHomeFeed.initializations==0,"cached launch must not redownload or retest");
  cached.start();check(Task.submissions==1,"retained ready ViewModel must not start again");
  reset();var first=new HomeInitializationViewModel();first.start();Task.run();
  check(first.state().getValue().ready(),"first setup must finish");
  check(MutableLiveData.emitted.stream().map(s->(State)s).anyMatch(s->s.showInitialization()&&s.percent()==5),
   "first install must show progress once real setup begins");
  check(ResourceUpdates.calls==1&&MobileHomeFeed.initializations==1,"first setup must do resource work");
  reset();MobileHomeFeed.fail=true;var failed=new HomeInitializationViewModel();failed.start();Task.run();
  check(failed.state().getValue().failed()&&failed.state().getValue().showInitialization(),"setup failure must show retry page");
  MobileHomeFeed.fail=false;failed.start();Task.run();
  check(failed.state().getValue().ready(),"retry must remain usable");
  reset();BundledSources.fail=true;var localFailure=new HomeInitializationViewModel();localFailure.start();Task.run();
  check(localFailure.state().getValue().failed()&&localFailure.state().getValue().showInitialization(),
   "zero-percent local read failure must release splash and show retry");
  System.out.println("PASS startup state transitions");
 }
}
""",
        }, "HomeStartupTest", [ROOT / "app/src/mobile/java/com/fongmi/android/tv/model/HomeInitializationViewModel.java"])

    def test_initial_config_event_does_not_rebuild_restored_home(self):
        source = (ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/activity/HomeActivity.java").read_text()
        method = method_source(source, "public void onConfigEvent(ConfigEvent event)")
        harness = """
public class HomeConfigEventTest {
 boolean loadingInitialConfig;int navigationChanges;
 void setNavigation(){navigationChanges++;}
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 """ + method + """
 public static void main(String[]args){
  var activity=new HomeConfigEventTest();activity.loadingInitialConfig=true;
  activity.onConfigEvent(new ConfigEvent(ConfigEvent.Type.COMMON));
  activity.onConfigEvent(new ConfigEvent(ConfigEvent.Type.VOD));
  check(RefreshEvent.homeRefreshes==0,"startup config load must not clear/rebuild cached home");
  check(!activity.loadingInitialConfig,"startup event suppression must only apply once");
  activity.onConfigEvent(new ConfigEvent(ConfigEvent.Type.VOD));
  check(RefreshEvent.homeRefreshes==1,"later explicit config changes must still refresh home");
  activity.onConfigEvent(new ConfigEvent(ConfigEvent.Type.BOOT));
  check(activity.navigationChanges==1&&LiveActivity.starts==1,"other config actions preserved");
  System.out.println("PASS startup config-event filtering");
 }
}
record ConfigEvent(Type type){enum Type{VOD,COMMON,BOOT}}
class RefreshEvent{static int homeRefreshes;static void home(){homeRefreshes++;}}
class LiveActivity{static int starts;static void start(Object activity){starts++;}}
"""
        self.compile_and_run({"HomeConfigEventTest.java": harness}, "HomeConfigEventTest", [])

    def compile_and_run(self, sources, main, production):
        with tempfile.TemporaryDirectory(prefix="tv-home-startup-") as directory:
            folder = Path(directory)
            paths = []
            for name, source in sources.items():
                path = folder / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(source, encoding="utf-8")
                paths.append(str(path))
            java_home = os.environ.get("JAVA_HOME")
            java = str(Path(java_home) / "bin/java") if java_home else "java"
            javac = str(Path(java_home) / "bin/javac") if java_home else "javac"
            subprocess.run([javac, "-encoding", "UTF-8", "-d", directory, *paths, *map(str, production)], check=True)
            completed = subprocess.run([java, "-cp", directory, main], capture_output=True, text=True, timeout=15)
            self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
            self.assertIn("PASS", completed.stdout)


if __name__ == "__main__":
    unittest.main()
