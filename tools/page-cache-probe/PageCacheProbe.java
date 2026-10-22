package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;
import androidx.lifecycle.Observer;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.model.PageCache;
import com.fongmi.android.tv.App;
import java.util.concurrent.*;
import java.util.HashMap;

public class PageCacheProbe extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args);
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {Bundle report=new Bundle();report.putString("result","FAIL");report.putString("error",android.util.Log.getStackTraceString(error));finish(0,report);});
        start(); }
    @Override public boolean onException(Object object, Throwable error) {
        Bundle report = new Bundle(); report.putString("result", "FAIL"); report.putString("error", android.util.Log.getStackTraceString(error)); finish(0, report); return true;
    }
    private static void check(boolean value, String why) { if (!value) throw new AssertionError(why); }
    private Result request(boolean home, boolean force, String page, String filter) throws Exception {
        CountDownLatch done = new CountDownLatch(1); Result[] output = {null};
        SiteViewModel model = new SiteViewModel();
        Observer<Result> listener = result -> { if(result != null) { output[0] = result; done.countDown(); } };
        runOnMainSync(() -> {
            model.getResult().observeForever(listener);
            if(home) model.homeContent(force);
            else { HashMap<String,String> filters = new HashMap<>(); filters.put("year", filter); model.categoryContent("page_fixture", "1", page, true, filters, force); }
        });
        check(done.await(25, TimeUnit.SECONDS), "listing request timed out");
        runOnMainSync(() -> model.getResult().removeObserver(listener));
        return output[0];
    }
    private String title(Result result) { return result.getList().get(0).getName(); }
    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            CountDownLatch loaded = new CountDownLatch(1);
            runOnMainSync(() -> VodConfig.load(Config.find("http://127.0.0.1:18751/config", "cache fixture", 0),new Callback(){public void success(){loaded.countDown();}}));
            check(loaded.await(20,TimeUnit.SECONDS), "configuration not loaded");
            String first = title(request(true,false,"1",""));
            check(first.equals(title(request(true,false,"1",""))), "home repeated network request");
            String refreshed = title(request(true,true,"1",""));
            check(!first.equals(refreshed), "pull refresh did not request remote");
            String category = title(request(false,false,"1","2026"));
            check(category.equals(title(request(false,false,"1","2026"))), "category repeated network request");
            check(!category.equals(title(request(false,false,"2","2026"))), "page collision");
            check(!category.equals(title(request(false,false,"1","2025"))), "filter collision");
            java.io.File folder = new java.io.File(App.get().getCacheDir(),"vod-pages");
            for(java.io.File file:folder.listFiles()) {
                var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file.toPath())).getAsJsonObject();
                json.addProperty("savedAt",System.currentTimeMillis()-PageCache.MAX_AGE-1000);
                java.nio.file.Files.writeString(file.toPath(), json.toString());
            }
            String expired = title(request(true,false,"1",""));
            check(!refreshed.equals(expired), "expired page did not refresh");
            try(var connection = new java.net.URL("http://127.0.0.1:18751/fail").openStream()) {connection.readAllBytes();}
            check(expired.equals(title(request(true,true,"1",""))), "failed refresh lost cached content");
            report.putString("result", "PASS: home/category cache hit, forced refresh, pagination/filter isolation, 24h expiry, failed refresh retains cache");
        } catch(Throwable e) {report.putString("result","FAIL");report.putString("error",e.toString());}
        finish(0,report);
    }
}
