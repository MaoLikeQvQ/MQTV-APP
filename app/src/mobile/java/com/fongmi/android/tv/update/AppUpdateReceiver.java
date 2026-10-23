package com.fongmi.android.tv.update;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.fongmi.android.tv.Updater;

/** System callbacks reconcile only our persisted DownloadManager task. */
public final class AppUpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
            PendingResult result = goAsync();
            Updater.create().downloadCompleted(intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1), result::finish);
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            Updater.create().replaced();
        }
    }
}
