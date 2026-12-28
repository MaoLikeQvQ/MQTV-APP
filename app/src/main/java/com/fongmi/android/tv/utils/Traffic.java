package com.fongmi.android.tv.utils;

import android.net.TrafficStats;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import com.fongmi.android.tv.App;

import java.text.DecimalFormat;

public class Traffic {

    private static final DecimalFormat format = new DecimalFormat("#.0");
    private static final int UID = App.get().getApplicationInfo().uid;
    private static final String UNIT_KB = " KB/s";
    private static final String UNIT_MB = " MB/s";

    private static long lastTotalRxBytes;
    private static long lastTimeStamp;

    public static void setSpeed(TextView view) {
        String speed = getSpeed();
        view.setVisibility(speed.isEmpty() ? View.GONE : View.VISIBLE);
        view.setText(speed);
    }

    /** App UID receive rate; omit unavailable samples and rates below one kilobyte per second. */
    public static String getSpeed() {
        long nowTimeStamp = SystemClock.elapsedRealtime();
        long nowTotalRxBytes = TrafficStats.getUidRxBytes(UID);
        if (nowTotalRxBytes == TrafficStats.UNSUPPORTED) return "";
        long elapsed = nowTimeStamp - lastTimeStamp;
        boolean measured = lastTimeStamp != 0 && elapsed > 0 && nowTotalRxBytes >= lastTotalRxBytes;
        double speed = measured ? (nowTotalRxBytes - lastTotalRxBytes) * 1000.0 / elapsed / 1024 : 0;
        lastTimeStamp = nowTimeStamp;
        lastTotalRxBytes = nowTotalRxBytes;
        if (!measured || speed < 1) return "";
        return speed < 1024 ? (long) speed + UNIT_KB : format.format(speed / 1024) + UNIT_MB;
    }

    public static void reset() {
        lastTotalRxBytes = 0;
        lastTimeStamp = 0;
    }
}
