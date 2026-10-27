package com.fongmi.android.tv.api;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

import com.fongmi.android.tv.api.config.ResourceUpdates;
import com.fongmi.android.tv.utils.Task;

import java.util.concurrent.Future;

public class ResourceUpdateJob extends JobService {
    private static final int ID = 7001;
    private Future<?> task;

    public static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (!ResourceUpdates.autoEnabled()) {
            scheduler.cancel(ID);
            return;
        }
        JobInfo existing = scheduler.getPendingJob(ID);
        if (existing == null || existing.getIntervalMillis() != ResourceUpdates.intervalMillis()) {
            int result = scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(context, ResourceUpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(ResourceUpdates.intervalMillis()).setPersisted(true).build());
            if (result != JobScheduler.RESULT_SUCCESS) android.util.Log.w("ResourceUpdateJob", "Cannot schedule resource update");
        }
    }

    public static void restartSchedule(Context context) {
        context.getSystemService(JobScheduler.class).cancel(ID);
        schedule(context);
    }

    @Override public boolean onStartJob(JobParameters params) {
        task = Task.submit(() -> {
            try {
                if (ResourceUpdates.isDue() && !ResourceUpdates.isRunning()) ResourceUpdates.refresh();
            } catch (Exception e) {
                android.util.Log.w("ResourceUpdateJob", "Resource update failed", e);
            } finally {
                jobFinished(params, false);
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (task != null) task.cancel(true);
        return true;
    }
}
