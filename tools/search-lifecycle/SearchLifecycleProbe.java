package com.fongmi.android.tv.probe;

import android.app.*;
import android.content.*;
import android.os.*;
import androidx.fragment.app.Fragment;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.search.TitleGroups;
import com.fongmi.android.tv.ui.activity.*;
import com.fongmi.android.tv.webui.NativeAppActivity;
import java.lang.reflect.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class SearchLifecycleProbe extends Instrumentation {
    <T> T main(Callable<T> action) throws Exception {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> { try { value.set(action.call()); } catch (Throwable e) { error.set(e); } });
        if (error.get() != null) throw new RuntimeException(error.get());
        return value.get();
    }
    Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }
    void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            startActivitySync(new Intent(getTargetContext(), NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            SearchActivity search = (SearchActivity) startActivitySync(new Intent(getTargetContext(), SearchActivity.class)
                    .putExtra("keyword", "龙餐馆").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Fragment collect = null;
            long until = SystemClock.elapsedRealtime() + 10000;
            while (collect == null && SystemClock.elapsedRealtime() < until) {
                collect = main(() -> search.getSupportFragmentManager().findFragmentByTag("CollectFragment"));
                SystemClock.sleep(100);
            }
            check(collect != null, "search fragment missing");
            Fragment fragment = collect;
            Object session = main(() -> field(fragment, "mSearch"));
            check(session != null, "search not started");
            // Use the real click entrypoint with a navigation fixture, independent of source availability.
            main(() -> {
                Vod vod = new Vod();
                vod.setName("搜索取消回归测试");
                vod.setId("search-cancel-probe");
                vod.setSite(VodConfig.get().getHome());
                Method click = fragment.getClass().getDeclaredMethod("onGroupClick", TitleGroups.Group.class);
                click.setAccessible(true);
                click.invoke(fragment, new TitleGroups.Group<Vod>("probe", vod.getName(), List.of(vod)));
                check(field(fragment, "mSearch") == null && field(fragment, "mPageSearch") == null, "sessions retained after click");
                check((boolean) field(session, "closed"), "all-sources session still open");
                for (String name : List.of("nodes", "subscriptions")) {
                    Object pool = field(session, name);
                    check((boolean) field(pool, "closed"), name + " still open");
                    check(((ExecutorService) field(pool, "workers")).isShutdown(), name + " workers still accepting tasks");
                    check(((ScheduledExecutorService) field(pool, "timer")).isShutdown(), name + " deadlines still running");
                }
                return null;
            });
            until = SystemClock.elapsedRealtime() + 15000;
            while (!main(() -> App.activity() instanceof VideoActivity) && SystemClock.elapsedRealtime() < until) SystemClock.sleep(200);
            check(main(() -> App.activity() instanceof VideoActivity), "detail page not reached");
            int count = main(() -> ((java.util.List<?>) field(fragment, "mBuckets")).size());
            long end = SystemClock.elapsedRealtime() + 65000;
            while (SystemClock.elapsedRealtime() < end) {
                check(main(() -> App.activity() instanceof VideoActivity), "left detail page unexpectedly");
                check(main(() -> ((java.util.List<?>) field(fragment, "mBuckets")).size() == count), "late search delivery");
                SystemClock.sleep(1000);
            }
            main(() -> { ((Activity) App.activity()).finish(); return null; });
            SystemClock.sleep(1000);
            check(main(() -> field(fragment, "mSearch") == null), "return restarted search");
            result.putString("result", "PASS: click cancels node/subscription pools and timers, no late updates or exit for 65s, back does not restart search");
        } catch (Throwable error) { result.putString("result", "FAIL: " + error); }
        finish(0, result);
    }
}
