package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.app.job.JobScheduler;
import android.os.Bundle;

import com.fongmi.android.tv.api.ResourceUpdateJob;
import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.Config;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Disposable emulator only. Use tools/resource-update-probe/fixture_server.py and reverse port 18749. */
public class ResourceUpdateProbe extends Instrumentation {
    private static final String BASE = "http://127.0.0.1:18749";

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void verifySource(String key) {
        var sites = SearchSources.initialSites();
        check(sites.size() == 1 && key.equals(sites.get(0).getKey()), "wrong selected search pool");
        check(key.equals(VodConfig.get().getHome().getKey()), "wrong home site");
        check(!VodConfig.get().getSite(key).isEmpty(), "source is not available to detail and playback");
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            check(Config.vod().isEmpty(), "requires a clean disposable emulator");
            VodSubscriptions.prepare();
            check(ResourceUpdates.refresh().updated() == 0 && SearchSources.initialSites().isEmpty(),
                    "unconfigured app must remain empty");
            var scheduler = getTargetContext().getSystemService(JobScheduler.class);
            ResourceUpdateJob.schedule(getTargetContext());
            check(scheduler.getPendingJob(7001) == null, "unexpected schedule before selection");

            String address = BASE + "/subscription?run=" + System.nanoTime();
            VodSubscriptions.save(0, address, "Fixture");
            int id = Config.vod().getId();
            verifySource("first");
            String original = Config.vod().snapshot();
            check(original != null && original.contains("sites"), "no persisted snapshot");
            VodSubscriptions.reset();
            VodSubscriptions.prepare();
            verifySource("first");

            // The second fixture request returns a different pool, all later ones fail.
            var outcome = ResourceUpdates.refresh();
            check(outcome.updated() == 1 && outcome.failed() == 0, "selected subscription failed to refresh");
            verifySource("second");
            check(VodConfig.get().getSite("first").isEmpty(), "obsolete site still available");
            String updated = Config.vod().snapshot();
            long success = ResourceUpdates.lastUpdated();
            check(success > 0 && !original.equals(updated), "successful update not persisted");
            try {
                ResourceUpdates.refresh();
                throw new AssertionError("expected fixture outage");
            } catch (IOException expected) {
                check(ResourceUpdates.lastUpdated() == success && ResourceUpdates.lastResult() < 0,
                        "failed refresh overwrote success metadata");
            }
            check(updated.equals(Config.vod().snapshot()), "failed refresh damaged the snapshot");
            verifySource("second");

            VodSubscriptions.save(0, BASE + "/empty", "Empty");
            int empty = Config.vod().getId();
            check(SearchSources.initialSites().isEmpty() && VodConfig.get().getSite("second").isEmpty(),
                    "empty subscription fell back to unrelated sources");
            VodSubscriptions.activate(id);
            verifySource("second");
            check(Config.vod().getId() == id && address.equals(Config.vod().getUrl()), "selection changed");
            ResourceUpdateJob.schedule(getTargetContext());
            var job = scheduler.getPendingJob(7001);
            check(job != null && job.isPersisted() && job.getIntervalMillis() == TimeUnit.DAYS.toMillis(7),
                    "missing seven-day job");

            VodSubscriptions.remove(empty);
            VodSubscriptions.remove(id);
            ResourceUpdateJob.restartSchedule(getTargetContext());
            check(Config.vod().isEmpty() && scheduler.getPendingJob(7001) == null, "last removal kept a job");
            report.putString("result", "PASS: selected refresh, cache, failure rollback, empty pool and job lifecycle");
        } catch (Throwable failure) {
            report.putString("result", "FAIL");
            report.putString("error", failure.toString());
        }
        finish(0, report);
    }
}
