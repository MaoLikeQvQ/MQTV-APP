package com.fongmi.android.tv.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.search.TitleGroups;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.activity.PlaybackActivity;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Demonstrates the real UI with the current resource pool; no CMS or media fixtures. */
final class SearchPlaybackDemoProbe {
    private final Instrumentation test;
    private WebView web;
    private SearchPlaybackDemoProbe(Instrumentation test) { this.test = test; }
    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    private <T> T main(Callable<T> task) throws Exception {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        test.runOnMainSync(() -> { try { value.set(task.call()); } catch (Throwable e) { error.set(e); } });
        if (error.get() != null) throw new IllegalStateException(error.get());
        return value.get();
    }
    private void waitFor(String label, long timeout, Callable<Boolean> condition) throws Exception {
        long end = SystemClock.elapsedRealtime() + timeout;
        while (SystemClock.elapsedRealtime() < end) { if (main(condition)) return; SystemClock.sleep(150); }
        throw new AssertionError("Timeout: " + label);
    }
    private Object field(Object o, String name) throws Exception {
        var f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o);
    }
    private TextView text(View root, String title) {
        if (root instanceof TextView v && title.contentEquals(v.getText())) return v;
        if (root instanceof ViewGroup group) for (int i=0; i<group.getChildCount(); i++) {
            TextView found = text(group.getChildAt(i), title); if (found != null) return found;
        }
        return null;
    }
    private void tap(View view) throws Exception {
        int[] p = main(() -> { check(view != null && view.isShown(), "Tap target unavailable"); int[] xy = new int[2]; view.getLocationOnScreen(xy); return new int[]{xy[0]+view.getWidth()/2, xy[1]+view.getHeight()/2}; });
        long down = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p[0], p[1], 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try { check(test.getUiAutomation().injectInputEvent(event,true), "Touch rejected"); } finally { event.recycle(); }
        }
    }
    private void screenshot(String name) throws Exception {
        SystemClock.sleep(1500);
        File dir = new File(test.getTargetContext().getExternalFilesDir(null),"search-playback-demo"); dir.mkdirs();
        Bitmap image = test.getUiAutomation().takeScreenshot(); check(image != null,"No screenshot");
        try (FileOutputStream out = new FileOutputStream(new File(dir,name+".png"))) { image.compress(Bitmap.CompressFormat.PNG,100,out); } finally { image.recycle(); }
    }
    private String js(String code) throws Exception {
        CountDownLatch done = new CountDownLatch(1); AtomicReference<String> result = new AtomicReference<>();
        main(() -> { web.evaluateJavascript(code, raw -> { result.set(raw); done.countDown(); }); return null; });
        check(done.await(5,TimeUnit.SECONDS),"JS timeout"); return result.get();
    }
    private void clickWeb(String label) throws Exception {
        js("window.dispatchEvent(new Event('native-player-show'))");
        SystemClock.sleep(200);
        String node = "Array.from(document.querySelectorAll('button')).find(b=>b.getAttribute('aria-label')===" + JSONObject.quote(label) + ")";
        check(!"null".equals(js(node+"?.getAttribute('aria-label')")),"Missing control "+label);
        js(node+".click()");
    }
    private void dom(String expression) throws Exception {
        long end=SystemClock.elapsedRealtime()+12000;
        while(SystemClock.elapsedRealtime()<end) {if("true".equals(js("Boolean("+expression+")")))return;SystemClock.sleep(150);}
        throw new AssertionError("DOM timeout: "+expression);
    }
    @SuppressWarnings("unchecked")
    private void run(Bundle result) throws Exception {
        HomeActivity home = (HomeActivity) test.startActivitySync(new Intent(test.getTargetContext(),HomeActivity.class).putExtra("home",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));
        waitFor("home search entry",20000,()->home.findViewById(R.id.search)!=null);
        tap(main(()->home.findViewById(R.id.search)));
        waitFor("search page",10000,()->App.activity() instanceof SearchActivity);
        SearchActivity search = main(()->(SearchActivity)App.activity());
        main(()-> { ((EditText)search.findViewById(R.id.keyword)).setText("粪作猎手"); return null; });
        String keyword = "粪作猎手挑战神作";
        waitFor("live keyword suggestion",25000,()->text(search.getWindow().getDecorView(),keyword)!=null);
        screenshot("01-keyword-suggestion");
        tap(main(()->text(search.getWindow().getDecorView(),keyword)));
        waitFor("search result fragment",10000,()->search.getSupportFragmentManager().findFragmentByTag("CollectFragment")!=null);
        var fragment = main(()->search.getSupportFragmentManager().findFragmentByTag("CollectFragment"));
        waitFor("real search results",60000,()-> {
            Object adapter=field(fragment,"mAdapter");
            return ((List<?>)field(adapter,"groups")).size()>0;
        });
        // Allow additional sources to be folded into the same title group.
        SystemClock.sleep(12000);
        List<TitleGroups.Group<Vod>> groups = main(()->(List<TitleGroups.Group<Vod>>)field(field(fragment,"mAdapter"),"groups"));
        JSONArray rows=new JSONArray();
        for (var group:groups) {
            check(TitleGroups.matchesKeyword(com.github.catvod.utils.Trans.t2s(group.title()),keyword),"Unrelated result still visible: "+group.title());
            JSONArray names=new JSONArray(); for(Vod vod:group.sources()) names.put(vod.getSiteName());
            rows.put(new JSONObject().put("title",group.title()).put("sources",names));
        }
        result.putString("groups",rows.toString());
        screenshot("02-merged-search-results");
        int index=-1;
        for(int i=0;i<groups.size();i++) if(!groups.get(i).title().contains("第二季")&&!groups.get(i).title().contains("解说")) {index=i;break;}
        check(index>=0,"No anime series result");
        int chosen=index;
        RecyclerView recycler=main(()->(RecyclerView)fragment.requireView().findViewById(R.id.recycler));
        main(()->{recycler.scrollToPosition(chosen);return null;});SystemClock.sleep(600);
        tap(main(()->recycler.findViewHolderForAdapterPosition(chosen).itemView));
        waitFor("real detail",15000,()->App.activity() instanceof VideoActivity);
        VideoActivity video=main(()->(VideoActivity)App.activity());
        waitFor("React controls",20000,()->{ View v=video.getWindow().getDecorView().findViewWithTag("native-player-controls"); if(v instanceof WebView w)web=w;return web!=null; });
        var method=PlaybackActivity.class.getDeclaredMethod("player");method.setAccessible(true);
        PlayerManager player=main(()->(PlayerManager)method.invoke(video));
        waitFor("detail episode list",30000,()->((RecyclerView)video.findViewById(R.id.episode)).getAdapter().getItemCount()>0);
        screenshot("03-anime-detail-and-sources");
        waitFor("external anime decoding",90000,()->player.isPlaying()&&player.getVideoWidth()>0&&player.getDuration()>0);
        long before=main(player::getPosition);SystemClock.sleep(2200);
        check(main(player::getPosition)>before+800,"Video position did not advance");
        result.putString("selectedTitle",groups.get(chosen).title());
        result.putInt("groupedSources",groups.get(chosen).sources().size());
        clickWeb("全屏");
        waitFor("landscape",10000,()->video.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE);
        dom("innerWidth>innerHeight && Math.abs(document.querySelector('[data-testid=\"native-player-controls\"]').getBoundingClientRect().width-innerWidth)<2");
        clickWeb("暂停");
        waitFor("paused for detail capture",10000,()->!player.isPlaying());
        screenshot("04-fullscreen-playback");
        clickWeb("选集");
        dom("document.querySelector('[role=\"dialog\"][aria-label=\"播放线路与选集\"]')");
        screenshot("05-lines-and-episodes");
        result.putString("lines",js("JSON.stringify(Array.from(document.querySelectorAll('[aria-label^=\"切换到\"]')).map(b=>b.textContent))"));
        clickWeb("关闭选集");
        dom("!document.querySelector('[role=\"dialog\"][aria-label=\"播放线路与选集\"]')");
        clickWeb("播放");
        SystemClock.sleep(3500);screenshot("06-playback-controls-hidden");
        result.putLong("durationMs",main(player::getDuration));
        result.putLong("positionMs",main(player::getPosition));
        result.putInt("videoWidth",main(player::getVideoWidth));
        result.putString("result","PASS");
    }
    static void run(Instrumentation test) {
        Bundle result=new Bundle(); SearchPlaybackDemoProbe probe=new SearchPlaybackDemoProbe(test);
        try {probe.run(result);} catch(Throwable e) {result.putString("result","FAIL"); result.putString("error",e.toString());try{probe.screenshot("failure");}catch(Exception ignored){}}
        try {
            JSONObject json=new JSONObject(); for(String key:result.keySet())json.put(key,result.get(key));
            Files.writeString(new File(test.getTargetContext().getExternalFilesDir(null),"search-playback-demo/report.json").toPath(),json.toString(2));
        }catch(Exception ignored){}
        test.finish("PASS".equals(result.getString("result"))?0:1,result);
    }
}
