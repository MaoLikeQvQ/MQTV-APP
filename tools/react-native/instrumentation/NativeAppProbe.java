package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.WebView;
import com.fongmi.android.tv.webui.NativeAppActivity;
import org.json.JSONObject;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Opt-in test of the actual packaged page and its native message bridge on an isolated emulator. */
public final class NativeAppProbe extends Instrumentation {
    private Bundle args;
    private WebView web;
    private int sequence;
    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args=args; start(); }
    private String js(String source) throws Exception {
        CountDownLatch latch=new CountDownLatch(1); AtomicReference<String> value=new AtomicReference<>();
        runOnMainSync(()->web.evaluateJavascript(source,result->{value.set(result);latch.countDown();}));
        if(!latch.await(10,TimeUnit.SECONDS))throw new AssertionError("JavaScript timeout");
        return value.get();
    }
    private void dom(String expression,long timeout) throws Exception {
        long end=SystemClock.elapsedRealtime()+timeout;
        while(SystemClock.elapsedRealtime()<end){if("true".equals(js("Boolean("+expression+")")))return;SystemClock.sleep(100);}
        throw new AssertionError("DOM timeout: "+expression);
    }
    private JSONObject call(String action,JSONObject params) throws Exception {
        String id="probe_"+(++sequence);
        JSONObject message=new JSONObject().put("protocolVersion",1).put("requestId",id).put("action",action).put("params",params);
        js("window.__probeResult=null;window.__probeListener=e=>{if(e.detail.requestId==="+JSONObject.quote(id)+"){window.__probeResult=e.detail;window.removeEventListener('native-app-response',window.__probeListener)}};window.addEventListener('native-app-response',window.__probeListener);window.NativeApp.postMessage("+JSONObject.quote(message.toString())+")");
        dom("window.__probeResult",180000);
        String encoded = js("JSON.stringify(window.__probeResult)");
        JSONObject response = new JSONObject(new org.json.JSONArray("[" + encoded + "]").getString(0));
        if(response.has("error"))throw new AssertionError(action+": "+response.getJSONObject("error").optString("message"));
        return response.getJSONObject("result");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private WebView findWeb(android.view.View view, String page) {
        if (view instanceof WebView candidate && candidate.getUrl() != null && candidate.getUrl().contains(page)) return candidate;
        if (view instanceof android.view.ViewGroup group) for (int i=0;i<group.getChildCount();i++) { WebView found=findWeb(group.getChildAt(i),page);if(found!=null)return found; }
        return null;
    }
    private WebView playerPage(android.app.Activity activity, String page) throws Exception {
        AtomicReference<WebView> found=new AtomicReference<>();long deadline=SystemClock.elapsedRealtime()+30000;
        while(SystemClock.elapsedRealtime()<deadline){runOnMainSync(()->found.set(findWeb(activity.getWindow().getDecorView(),page)));if(found.get()!=null)return found.get();SystemClock.sleep(100);}
        throw new AssertionError("Missing packaged player page: "+page);
    }
    private void playback(JSONObject identity, boolean tv) throws Exception {
        var monitor=addMonitor("com.fongmi.android.tv.ui.activity.VideoActivity",null,false);
        call("playback.open",identity);
        android.app.Activity player=waitForMonitorWithTimeout(monitor,30000);removeMonitor(monitor);
        check(player!=null,"Playback activity not opened");
        WebView appPage=web;
        try {
            if(!tv){web=playerPage(player,"nativeDetail=1");dom("document.querySelector('[data-native-video-viewport]') && document.body.textContent.includes('控件对接测试')",30000);}
            web=playerPage(player,"nativePlayer=1");
            js("window.__player=null;window.addEventListener('native-player-state',e=>window.__player=e.detail)");
            dom("window.__player && window.__player.durationMs>0 && window.__player.positionMs>0",45000);
            js("window.NativePlayer.postMessage(JSON.stringify({action:'pause'}))");
            dom("window.__player && !window.__player.playing",10000);
            js("window.NativePlayer.postMessage(JSON.stringify({action:'play'}))");
            dom("window.__player?.playing",10000);
            if(tv){
                sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_DOWN);
                dom("document.activeElement?.tagName === 'BUTTON' || document.activeElement?.tagName === 'INPUT'",10000);
                var pickerMonitor=addMonitor("com.fongmi.android.tv.ui.activity.FileActivity",null,false);
                js("window.NativePlayer.postMessage(JSON.stringify({action:'chooseSubtitle'}))");
                android.app.Activity picker=waitForMonitorWithTimeout(pickerMonitor,10000);removeMonitor(pickerMonitor);
                check(picker!=null,"TV subtitle fallback picker did not open");
                runOnMainSync(picker::finish);
            }
            if(!tv){
                check("false".equals(js("window.__player.fullscreen")),"Mobile detail started fullscreen");
                js("window.NativePlayer.postMessage(JSON.stringify({action:'fullscreen'}))");
                dom("window.__player?.fullscreen",10000);
                sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                dom("window.__player && !window.__player.fullscreen",10000);
                web=playerPage(player,"nativeDetail=1");
                dom("document.querySelector('[data-native-video-viewport]').getBoundingClientRect().height>0",10000);
            }
            java.io.File directory=new java.io.File(getTargetContext().getExternalFilesDir(null),"react-native-probe");directory.mkdirs();
            var screenshot=getUiAutomation().takeScreenshot();check(screenshot!=null,"Screenshot missing");
            try(var output=new java.io.FileOutputStream(new java.io.File(directory,tv?"tv-player.png":"tablet".equals(args.getString("displayMode"))?"tablet-detail.png":"embedded-detail.png"))){screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output);}finally{screenshot.recycle();}
        } finally {runOnMainSync(player::finish);web=appPage;}
    }
    @Override public void onStart(){
        Bundle result=new Bundle(); NativeAppActivity activity=null;
        try {
            if ("true".equals(args.getString("quarkOnly"))) {
                result.putAll(com.fongmi.android.tv.api.netdisk.NativeQuarkChecks.run(args));
                return;
            }
            if (java.util.Set.of("phone", "tablet", "tv").contains(args.getString("displayMode", "auto"))) com.github.catvod.utils.Prefers.put("react_display_mode", args.getString("displayMode"));
            activity=(NativeAppActivity)startActivitySync(new Intent(getTargetContext(),NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            NativeAppActivity host=activity;
            runOnMainSync(()->web=host.getWindow().getDecorView().findViewWithTag("native-react-app"));
            check(web!=null,"Production WebView missing");
            dom("window.NativeApp && document.querySelector('#root')?.children.length",30000);
            if ("true".equals(args.getString("safeAreaOnly"))) {
                AtomicReference<String> failure = new AtomicReference<>();
                runOnMainSync(() -> {
                    var decor = host.getWindow().getDecorView();
                    var insets = androidx.core.view.ViewCompat.getRootWindowInsets(decor);
                    if (insets == null) { failure.set("System insets missing"); return; }
                    var safe = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
                    int[] origin = new int[2], content = new int[2];
                    decor.getLocationOnScreen(origin);
                    web.getLocationOnScreen(content);
                    if (content[1] < origin[1] + safe.top
                            || content[1] + web.getHeight() > origin[1] + decor.getHeight() - safe.bottom
                            || content[0] < origin[0] + safe.left
                            || content[0] + web.getWidth() > origin[0] + decor.getWidth() - safe.right)
                        failure.set("WebView viewport overlaps system bars/cutout: top=" + content[1]
                                + ", required=" + (origin[1] + safe.top));
                    if (!insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.statusBars()))
                        failure.set("Status bar hidden on ordinary page");
                });
                check(failure.get() == null, failure.get());
                result.putString("result", "PASS");
                result.putString("checks", "ordinary page status bar visible; WebView bounds clear system bars and cutout");
                return;
            }
            dom("!document.querySelector('.native-startup')",180000);
            if ("true".equals(args.getString("quarkAuthUiOnly"))) {
                js("window.dispatchEvent(new CustomEvent('native-app-event',{detail:{type:'navigation.route',payload:{route:'my'}}}))");
                dom("Array.from(document.querySelectorAll('button')).some(b=>b.textContent.trim()==='授权管理')",10000);
                js("Array.from(document.querySelectorAll('button')).find(b=>b.textContent.trim()==='授权管理').click()");
                dom("document.body.textContent.includes('管理保存在本机的网盘授权')",10000);
                JSONObject metadata = call("authorization.get",new JSONObject());
                check(!metadata.has("cookie") && !metadata.has("authorizationCode"), "Credential leaked into metadata");
                js("document.querySelector('[data-tv-focus=authorization-qr]').click()");
                dom("document.querySelector('img[alt=夸克网盘登录二维码]')?.naturalWidth>0",30000);
                result.putString("result", "PASS");
                result.putString("checks", "packaged React authorization entry; native metadata excludes credentials; real Quark QR generated and rendered");
                return;
            }
            if ("true".equals(args.getString("playbackStartupOnly"))) {
                JSONObject home = call("home.load", new JSONObject().put("channel", "recommend").put("page", 1));
                check(home.getJSONArray("items").length() > 0, "No current home item to open");
                JSONObject video = home.getJSONArray("items").getJSONObject(0);
                if (args.containsKey("searchKeyword")) {
                    JSONObject search = call("search.start", new JSONObject().put("keyword", args.getString("searchKeyword")));
                    long deadline = SystemClock.elapsedRealtime() + 90000;
                    while (!search.optBoolean("completed") && SystemClock.elapsedRealtime() < deadline) {
                        SystemClock.sleep(500);
                        search = call("search.snapshot", new JSONObject().put("sessionId", search.getString("sessionId")));
                    }
                    check(search.getJSONArray("items").length() > 0, "No search result to open");
                    video = search.getJSONArray("items").getJSONObject(0);
                    if (args.containsKey("sourceKey")) {
                        JSONObject selected = null;
                        for (int i = 0; i < search.getJSONArray("items").length() && selected == null; i++) {
                            JSONObject group = search.getJSONArray("items").getJSONObject(i);
                            var sources = group.getJSONArray("searchSources");
                            for (int j = 0; j < sources.length(); j++) {
                                JSONObject source = sources.getJSONObject(j);
                                if (source.getString("siteKey").equals(args.getString("sourceKey"))) {
                                    selected = new JSONObject(source.toString()).put("searchSources", sources); break;
                                }
                            }
                        }
                        check(selected != null, "Requested source absent from results");
                        video = selected;
                    }
                }
                var monitor = addMonitor("com.fongmi.android.tv.ui.activity.VideoActivity", null, false);
                call("playback.open", new JSONObject().put("siteKey", video.getString("siteKey"))
                        .put("vodId", video.getString("vodId")).put("cid", video.getInt("cid"))
                        .put("searchSources", video.optJSONArray("searchSources")));
                android.app.Activity player = waitForMonitorWithTimeout(monitor, 30000);
                removeMonitor(monitor);
                check(player != null, "Playback activity not opened");
                try {
                    web = playerPage(player, "nativeDetail=1");
                    dom("document.querySelector('[data-native-video-viewport]')", 20000);
                    web = playerPage(player, "nativePlayer=1");
                    dom("document.querySelector('#root')?.children.length", 20000);
                    js("window.__startupPlayer=null;window.addEventListener('native-player-state',e=>window.__startupPlayer=e.detail)");
                    dom("window.__startupPlayer?.positionMs>0 && window.__startupPlayer?.playing", 45000);
                    js("window.NativePlayer.postMessage(JSON.stringify({action:'pause'}))");
                    dom("window.__startupPlayer && !window.__startupPlayer.playing", 10000);
                    js("window.NativePlayer.postMessage(JSON.stringify({action:'play'}))");
                    dom("window.__startupPlayer?.playing", 10000);
                    js("window.NativePlayer.postMessage(JSON.stringify({action:'fullscreen'}))");
                    dom("window.__startupPlayer?.fullscreen", 10000);
                    js("window.NativePlayer.postMessage(JSON.stringify({action:'exitFullscreen'}))");
                    dom("window.__startupPlayer && !window.__startupPlayer.fullscreen", 10000);
                    SystemClock.sleep(20000);
                    check(!player.isFinishing() && !player.isDestroyed(), "Playback page closed during startup");
                    result.putString("result", "PASS");
                    result.putString("checks", "selected item decodes and advances, pause/resume, fullscreen/exit command; process survives for 20 seconds");
                } finally { runOnMainSync(player::finish); }
                return;
            }
            if ("tv".equals(args.getString("displayMode"))) dom("document.querySelector('.tv-app')",10000);
            JSONObject before=call("settings.get",new JSONObject());
            call("settings.set",new JSONObject().put("key","displayMode").put("value","tv"));
            check("tv".equals(call("environment.get",new JSONObject()).getString("displayOverride")),"Native display override ignored");
            call("settings.set",new JSONObject().put("key","displayMode").put("value",before.optString("displayMode","auto")));
            String fixture=args.getString("fixtureConfig");
            check(fixture!=null,"fixtureConfig required");
            JSONObject config=call("config.set",new JSONObject().put("url",fixture));
            check(config.getJSONArray("sites").length()==2,"Real fixture config was not loaded");
            JSONObject identity=new JSONObject().put("siteKey","control_a").put("vodId","control_a_1").put("cid",config.getInt("id"));
            JSONObject detail=call("detail.load",identity);
            check(detail.getJSONArray("sources").getJSONObject(0).getJSONArray("episodes").length()==12,"Real detail episodes missing");
            call("favorites.set",new JSONObject(identity.toString()).put("selected",true));
            check(call("favorites.list",new JSONObject()).getJSONArray("items").length()>0,"Favorite not persisted");
            call("favorites.set",new JSONObject(identity.toString()).put("selected",false));
            JSONObject groups = call("live.configure", new JSONObject().put("url", fixture.replace("/config", "/live.m3u")));
            check(groups.getJSONArray("items").length() > 0, "Real M3U groups missing");
            String groupId = groups.getJSONArray("items").getJSONObject(0).getString("id");
            check(call("live.channels", new JSONObject().put("groupId", groupId)).getJSONArray("items").length() == 1, "Real M3U channel missing");
            js("window.dispatchEvent(new CustomEvent('native-app-event',{detail:{type:'navigation.route',payload:{route:'my'}}}))");
            dom("document.querySelector('[data-route=\"my\"]') || document.body.textContent.includes('资源更新')",10000);
            if ("true".equals(args.getString("playback"))) {
                playback(identity, "tv".equals(args.getString("displayMode")));
                result.putString("playbackChecks", "real fixture decode/advancing position, pause/resume" + ("tv".equals(args.getString("displayMode")) ? ", TV React controls" : ", embedded React/native video, fullscreen and native back restore"));
            }
            result.putString("result","PASS");
            result.putString("checks","production React page, real WebMessageListener, settings persistence/display override, HTTP config, detail/episodes, Room favorite add/remove, M3U groups/channels, React navigation");
        } catch(Throwable error){result.putString("result","FAIL");result.putString("error",error.toString());}
        finally {if(activity!=null){NativeAppActivity host=activity;runOnMainSync(host::finish);}finish("PASS".equals(result.getString("result"))?0:1,result);}
    }
}
