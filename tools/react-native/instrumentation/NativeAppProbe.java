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
            if (java.util.Set.of("phone", "tablet", "tv").contains(args.getString("displayMode", "auto"))) com.github.catvod.utils.Prefers.put("react_display_mode", args.getString("displayMode"));
            activity=(NativeAppActivity)startActivitySync(new Intent(getTargetContext(),NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            NativeAppActivity host=activity;
            runOnMainSync(()->web=host.getWindow().getDecorView().findViewWithTag("native-react-app"));
            check(web!=null,"Production WebView missing");
            dom("window.NativeApp && document.querySelector('#root')?.children.length",30000);
            dom("!document.querySelector('.native-startup')",180000);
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
